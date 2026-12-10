package com.studentunion.content.infrastructure;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.content.application.ContentAudit;
import com.studentunion.shared.order.testsupport.OrderEndpoint;
import com.studentunion.shared.order.testsupport.OrderEndpointContract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql(statements = {
        "TRUNCATE city, site_notice, faq_item, announcement, admin_audit_log CASCADE",
        "INSERT INTO city(code,name,site_domain) VALUES ('cd','成都','cd.example.org'),('cq','重庆','cq.example.org')"
})
@DisplayName("CMS 展示与置顶顺序")
class ContentOrderPersistenceTests extends OrderEndpointContract {
    private static final OrderEndpoint NOTICES = new OrderEndpoint("site_notice", "content/notices",
            "content/notices/order", ContentAudit.NOTICES_REORDERED.code(), """
                {"title":"{name}","summary":"摘要","content":"通知正文","startsAt":"2026-01-01T00:00:00Z",
                "endsAt":"2027-01-01T00:00:00Z","enabled":true}
                """, "{\"cityCode\":null}");
    private static final OrderEndpoint FAQS = new OrderEndpoint("faq_item", "content/faqs",
            "content/faqs/order", ContentAudit.FAQS_REORDERED.code(), """
                {"question":"{name}","answer":"正文","category":"","keywords":[]}
                """, "{\"cityCode\":null}");
    private static final OrderEndpoint ANNOUNCEMENTS = new OrderEndpoint("announcement", "content/announcements",
            "content/announcements/pin-order", ContentAudit.ANNOUNCEMENTS_PIN_ORDER_UPDATED.code(), """
                {"category":"OFFICIAL","title":"{name}","summary":"摘要","body":"正文","sourceName":"编辑部"}
                """, "{\"cityCode\":null}");

    static List<OrderEndpoint> endpoints() {
        return List.of(NOTICES, FAQS, ANNOUNCEMENTS);
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    @DisplayName("显式 null 可重排全站稿件，遗漏 cityCode 时返回 400")
    void requiresExplicitScope(OrderEndpoint endpoint) throws Exception {
        ObjectNode item = createItem(endpoint, "aa", 5);
        ObjectNode request = batch(endpoint, item);
        request.remove("cityCode");

        write(patch(ADMIN + endpoint.order()), request).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    @DisplayName("全站和分城稿件混排时，两种作用域均拒绝整批")
    void rejectsMixedScope(OrderEndpoint endpoint) throws Exception {
        ObjectNode global = createItem(endpoint, "aa", 5);
        ObjectNode local = createItem(endpoint, "bb", 7);
        jdbc.sql("UPDATE " + endpoint.table() + " SET city_code='cd' WHERE id=?")
                .param(UUID.fromString(local.required("id").asString())).update();
        ObjectNode request = batch(endpoint, global, local);

        write(patch(ADMIN + endpoint.order()), request).andExpect(status().isNotFound());
        write(patch(ADMIN + endpoint.order()), request.put("cityCode", "cd")).andExpect(status().isNotFound());

        assertThat(stored(endpoint, global, "version")).isZero();
        assertThat(stored(endpoint, local, "version")).isZero();
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    @DisplayName("后台列表将序号较小的稿件排在后创建的其他稿件之前")
    void sortsAdminList(OrderEndpoint endpoint) throws Exception {
        ObjectNode first = createItem(endpoint, "aa", 1);
        createItem(endpoint, "bb", 5);
        if (endpoint == ANNOUNCEMENTS)
            createItem(endpoint, "ordinary", null);

        mvc.perform(get(ADMIN + endpoint.resource()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(first.required("id").asString()));
    }

    @ParameterizedTest
    @MethodSource("endpoints")
    @DisplayName("重排已生效或已发布的稿件时，发布决定、生效窗口和正文时间保留原值")
    void preservesPublication(OrderEndpoint endpoint) throws Exception {
        ObjectNode item = createItem(endpoint, "aa", 9);
        UUID id = UUID.fromString(item.required("id").asString());
        String columns = switch (endpoint.table()) {
            case "announcement" -> "publish_status, published_at, pinned";
            case "faq_item" -> "publish_status, updated_at";
            default -> "enabled, starts_at, ends_at";
        };
        if (endpoint != NOTICES) {
            String sql = "UPDATE " + endpoint.table() + " SET publish_status='PUBLISHED'"
                    + (endpoint == ANNOUNCEMENTS ? ", published_at=now()" : "") + " WHERE id=?";
            jdbc.sql(sql).param(id).update();
        }
        String snapshot = "SELECT " + columns + " FROM " + endpoint.table() + " WHERE id=?";
        Map<String, Object> before = jdbc.sql(snapshot).param(id).query().singleRow();

        write(patch(ADMIN + endpoint.order()), batch(endpoint, item)).andExpect(status().isOk());

        assertThat(jdbc.sql(snapshot).param(id).query().singleRow()).isEqualTo(before);
    }

    @Test
    @DisplayName("混入未置顶公告时整批返回状态冲突")
    void rejectsUnpinned() throws Exception {
        ObjectNode pin = createItem(ANNOUNCEMENTS, "aa", 8);
        ObjectNode ordinary = createItem(ANNOUNCEMENTS, "bb", null);

        write(patch(ADMIN + ANNOUNCEMENTS.order()), batch(ANNOUNCEMENTS, pin, ordinary))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));

        assertThat(stored(ANNOUNCEMENTS, pin, "pin_order")).isEqualTo(8);
    }

    @Test
    @DisplayName("单条置顶省略序号时仅在同作用域已置顶公告中追加")
    void appendsPinInScope() throws Exception {
        createItem(ANNOUNCEMENTS, "aa", 9);
        ObjectNode ordinary = createItem(ANNOUNCEMENTS, "bb", null);
        ObjectNode local = object(ANNOUNCEMENTS.fields().replace("{name}", "cc"))
                .put("cityCode", "cq").put("pinned", true).put("pinOrder", 90);
        write(post(ADMIN + ANNOUNCEMENTS.resource()), local).andExpect(status().isCreated());
        jdbc.sql("UPDATE announcement SET pin_order=80 WHERE NOT pinned").update();

        write(patch(ADMIN + ANNOUNCEMENTS.resource() + "/{id}/pin", ordinary.required("id").asString()),
                json.createObjectNode().put("pinned", true).put("expectedVersion",
                        ordinary.required("expectedVersion").asLong()))
                .andExpect(status().isOk());

        assertThat(stored(ANNOUNCEMENTS, ordinary, "pin_order")).isEqualTo(10);
    }

    static List<OrderEndpoint> bulletins() {
        return List.of(NOTICES, FAQS);
    }

    @ParameterizedTest
    @MethodSource("bulletins")
    @DisplayName("分城已有较大序号时，全站第一项仍从零追加")
    void appendsGlobalBulletin(OrderEndpoint endpoint) throws Exception {
        ObjectNode local = object(endpoint.fields().replace("{name}", "aa")).put("cityCode", "cd").put("sortOrder", 80);
        write(post(ADMIN + endpoint.resource()), local).andExpect(status().isCreated());

        ObjectNode first = createItem(endpoint, "bb", null);

        assertThat(stored(endpoint, first, "sort_order")).isZero();
    }
}
