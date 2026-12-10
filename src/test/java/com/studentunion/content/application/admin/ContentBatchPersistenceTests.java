package com.studentunion.content.application.admin;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.content.application.ContentAudit;
import com.studentunion.content.application.admin.draft.FaqDraft;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.AdminWriteHttp;
import com.studentunion.shared.web.trace.RequestIdFilter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql(statements = """
        INSERT INTO city(code,name,site_domain,enabled) VALUES ('cd','成都','cd.example.org',true),
            ('cq','重庆','cq.example.org',true) ON CONFLICT DO NOTHING;
        """)
@DisplayName("内容批量写的提交边界与逐条审计")
class ContentBatchPersistenceTests extends AdminWriteHttp {
    private static final String CONTENT = ADMIN + "content/";
    @Autowired
    BatchExecutionSupport batches;
    @Autowired
    FaqEditor faqs;
    @Autowired
    TransactionTemplate transactions;

    @ParameterizedTest
    @MethodSource("statusOperations")
    @DisplayName("批量状态操作更新版本并沿用单条业务的审计动作与所属城市")
    void updatesVersions(String resource, String action, String fields, AuditAction auditAction) throws Exception {
        VersionedTarget<UUID> item = draft(resource, "cd");
        if (action.equals("unpublish"))
            item = publish(resource, item);

        String trace = batch(resource + "/batch-" + action, object(fields), List.of(item))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.items[0].version").value(item.expectedVersion() + 1))
                .andReturn().getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);

        assertThat(jdbc.sql("SELECT action FROM admin_audit_log WHERE trace_id=? AND target_id=? AND city_code='cd'")
                .params(trace, item.id().toString()).query(String.class).list()).containsExactly(auditAction.code());
    }

    private static Stream<Arguments> statusOperations() {
        return Stream.of(
                Arguments.of("notices", "status", "{\"enabled\":true,\"cityCode\":\"cd\"}",
                        ContentAudit.NOTICE_STATUS_CHANGED),
                Arguments.of("announcements", "unpublish", "{\"cityCode\":\"cd\"}",
                        ContentAudit.ANNOUNCEMENT_UNPUBLISHED),
                Arguments.of("entertainments", "unpublish", "{}", ContentAudit.ENTERTAINMENT_UNPUBLISHED),
                Arguments.of("entertainments", "featured", "{\"featured\":true}", ContentAudit.ENTERTAINMENT_FEATURED),
                Arguments.of("faqs", "publish", "{}", ContentAudit.FAQ_PUBLISHED),
                Arguments.of("faqs", "unpublish", "{\"cityCode\":\"cd\"}", ContentAudit.FAQ_UNPUBLISHED));
    }

    @ParameterizedTest
    @ValueSource(strings = {"announcements", "entertainments"})
    @DisplayName("预约发布中异城项与过时版本分别失败，同城有效稿件按指定时间发布")
    void scopedScheduledPublication(String resource) throws Exception {
        VersionedTarget<UUID> other = draft(resource, "cq");
        VersionedTarget<UUID> stale = draft(resource, "cd");
        VersionedTarget<UUID> valid = draft(resource, "cd");
        String future = "2099-02-01T00:00:00Z";
        ObjectNode fields = json.createObjectNode().put("cityCode", "cd").put("publishedAt", future);

        batch(resource + "/batch-publish", fields, List.of(other, new VersionedTarget<>(stale.id(), 99L), valid))
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(1))
                .andExpect(jsonPath("$.items[0].errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.items[1].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[2].version").value(valid.expectedVersion() + 1));

        mvc.perform(get(CONTENT + resource + "/{id}", valid.id())).andExpect(jsonPath("$.publishedAt").value(future));
        mvc.perform(get(CONTENT + resource + "/{id}", other.id()))
                .andExpect(jsonPath("$.publishStatus").value("DRAFT"));
        mvc.perform(get(CONTENT + resource + "/{id}", stale.id()))
                .andExpect(jsonPath("$.publishStatus").value("DRAFT"));
    }

    @Test
    @DisplayName("批量置顶按输入顺序追加到所属城市已有公告末尾")
    void appendsPinnedInOrder() throws Exception {
        VersionedTarget<UUID> existing = draft("announcements", "cd");
        jdbc.sql("UPDATE announcement SET pinned=true,pin_order=42 WHERE id=?").param(existing.id()).update();
        VersionedTarget<UUID> first = draft("announcements", "cd");
        VersionedTarget<UUID> second = draft("announcements", "cd");

        batch("announcements/batch-pin", object("{\"pinned\":true}"), List.of(second, first))
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(2));

        assertThat(jdbc.sql("SELECT id FROM announcement WHERE id IN (?,?) AND pinned ORDER BY pin_order")
                .params(first.id(), second.id()).query(UUID.class).list()).containsExactly(second.id(), first.id());
        assertThat(jdbc.sql("SELECT pin_order FROM announcement WHERE id IN (?,?) ORDER BY pin_order")
                .params(first.id(), second.id()).query(Integer.class).list()).containsExactly(43, 44);
    }

    @ParameterizedTest
    @ValueSource(strings = {"notices", "announcements", "entertainments", "faqs"})
    @DisplayName("删除成功时目标消失，回执版本为空且原理由随单条审计保存")
    void deletes(String resource) throws Exception {
        VersionedTarget<UUID> item = draft(resource, "cd");

        String trace = batch(resource + "/batch-delete", object("{\"reason\":\"重复录入\"}"), List.of(item))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.items[0].version").value(nullValue()))
                .andReturn().getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);

        mvc.perform(get(CONTENT + resource + "/{id}", item.id())).andExpect(status().isNotFound());
        assertThat(jdbc.sql("SELECT reason FROM admin_audit_log WHERE trace_id=? AND target_id=?")
                .params(trace, item.id().toString()).query(String.class).single()).isEqualTo("重复录入");
    }

    @Test
    @DisplayName("已发布稿件拒绝删除，前后两个草稿均已删除且成功审计共享请求标识")
    void publishedItemSurvives() throws Exception {
        VersionedTarget<UUID> first = draft("faqs", "cd");
        VersionedTarget<UUID> published = publish("faqs", draft("faqs", "cd"));
        VersionedTarget<UUID> last = draft("faqs", "cq");

        String trace = batch("faqs/batch-delete", object("{\"reason\":\"过期草稿\"}"), List.of(first, published, last))
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(2))
                .andExpect(jsonPath("$.failedCount").value(1))
                .andExpect(jsonPath("$.items[1].errorCode").value("CONFLICT"))
                .andReturn().getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER);

        assertThat(jdbc.sql("SELECT id FROM faq_item WHERE id IN (?,?,?)").params(first.id(), published.id(), last.id())
                .query(UUID.class).list()).containsExactly(published.id());
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE trace_id=? AND action=?")
                .params(trace, ContentAudit.FAQ_DELETED.code()).query(String.class).list())
                .containsExactlyInAnyOrder(first.id().toString(), last.id().toString());
    }

    @Test
    @DisplayName("单条服务保存后抛错时其稿件和审计一起回滚，另一项即使外层回滚仍已提交")
    void rollbackAfterSave() {
        var draft = new FaqDraft("cd", "常见问题", "回答", "", List.of(), 0, null);
        ContentRevision first = faqs.create(draft);
        ContentRevision second = faqs.create(draft);
        var blocked = new VersionedTarget<>(first.id(), first.version());
        var valid = new VersionedTarget<>(second.id(), second.version());

        transactions.executeWithoutResult(outer -> {
            BatchOperationResult result = batches.execute(List.of(blocked, valid), (id, version) -> {
                long saved = faqs.publish(id, "cd", version).version();
                if (id.equals(blocked.id()))
                    throw new ConflictException("该项后续操作发生冲突");
                return saved;
            });
            assertThat(result.succeededCount()).isOne();
            outer.setRollbackOnly();
        });

        assertThat(jdbc.sql("SELECT id FROM faq_item WHERE id IN (?,?) AND publish_status='PUBLISHED'")
                .params(blocked.id(), valid.id()).query(UUID.class).list()).containsExactly(valid.id());
        assertThat(jdbc.sql("SELECT target_id FROM admin_audit_log WHERE target_id IN (?,?) AND action=?")
                .params(blocked.id().toString(), valid.id().toString(), ContentAudit.FAQ_PUBLISHED.code())
                .query(String.class).list()).containsExactly(valid.id().toString());
    }

    private VersionedTarget<UUID> draft(String resource, String city) throws Exception {
        ObjectNode fields = switch (resource) {
            case "notices" -> object("""
                    {"title":"通知","summary":"摘要","content":"正文","startsAt":"2026-01-01T00:00:00Z"}
                    """);
            case "announcements" -> object("""
                    {"category":"OFFICIAL","title":"公告","summary":"摘要","body":"正文","sourceName":"编辑"}
                    """);
            case "entertainments" -> object("""
                    {"category":"VPN","title":"指南","summary":"摘要","body":"正文","featured":false}
                    """);
            case "faqs" -> object("""
                    {"question":"常见问题","answer":"回答","category":"","keywords":[]}
                    """);
            default -> throw new IllegalArgumentException(resource);
        };
        JsonNode created = body(
                write(post(CONTENT + resource), fields.put("cityCode", city)).andExpect(status().isCreated()));
        return new VersionedTarget<>(UUID.fromString(created.required("id").asString()),
                created.required("version").asLong());
    }

    private VersionedTarget<UUID> publish(String resource, VersionedTarget<UUID> item) throws Exception {
        JsonNode published = body(write(post(CONTENT + resource + "/{id}/publish", item.id()),
                json.createObjectNode().put("expectedVersion", item.expectedVersion())).andExpect(status().isOk()));
        return new VersionedTarget<>(item.id(), published.required("version").asLong());
    }

    private ResultActions batch(String route, ObjectNode fields, List<VersionedTarget<UUID>> items) throws Exception {
        fields.set("items", json.valueToTree(items));
        return write(post(CONTENT + route).header(CityContextResolver.CITY_HEADER, "INVALID"), fields);
    }
}
