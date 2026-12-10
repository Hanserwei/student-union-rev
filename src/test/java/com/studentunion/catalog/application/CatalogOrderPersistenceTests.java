package com.studentunion.catalog.application;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.shared.order.testsupport.OrderEndpoint;
import com.studentunion.shared.order.testsupport.OrderEndpointContract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql(statements = {
        "TRUNCATE city, tag_group, admin_audit_log CASCADE",
        "INSERT INTO city(code,name,site_domain) VALUES ('cd','成都','cd.example.org'),('cq','重庆','cq.example.org')",
        "INSERT INTO tag_group(id,code,name) VALUES ('00000000-0000-0000-0000-000000000011','parent','甲组'),('00000000-0000-0000-0000-000000000012','other','乙组')"
})
@DisplayName("标签及专区展示顺序")
class CatalogOrderPersistenceTests extends OrderEndpointContract {
    private static final String OTHER_GROUP = "00000000-0000-0000-0000-000000000012";
    private static final OrderEndpoint GROUPS = new OrderEndpoint("tag_group", "tag-groups",
            "tag-groups/order", CatalogAudit.TAG_GROUPS_REORDERED.code(), """
                {"code":"{name}","name":"{name}","multiSelect":true,"enabled":true}
                """, "{}");
    private static final OrderEndpoint TAGS = new OrderEndpoint("tag", "tags",
            "tag-groups/00000000-0000-0000-0000-000000000011/tags/order", CatalogAudit.TAGS_REORDERED.code(), """
                {"code":"{name}","name":"{name}","groupId":"00000000-0000-0000-0000-000000000011",
                "description":"词条","quickFilter":false,"enabled":true}
                """, "{}");
    private static final OrderEndpoint COLLECTIONS = new OrderEndpoint("collection", "collections",
            "collections/order", CatalogAudit.COLLECTIONS_REORDERED.code(), """
                {"cityCode":"cd","title":"专区","slug":"{name}","ruleMode":"MANUAL"}
                """, "{\"cityCode\":\"cd\"}");

    static List<OrderEndpoint> endpoints() {
        return List.of(GROUPS, TAGS, COLLECTIONS);
    }

    @ParameterizedTest
    @ValueSource(strings = {OTHER_GROUP, "00000000-0000-0000-0000-000000000099"})
    @DisplayName("标签的排序路径指向其他或不存在的分组时返回 404")
    void rejectsForeignGroup(String group) throws Exception {
        ObjectNode tag = createItem(TAGS, "aa", 9);

        write(patch(ADMIN + "tag-groups/{id}/tags/order", group), batch(TAGS, tag))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("标签移至另一分组时，省略排序保留其原序号")
    void movePreservesOrder() throws Exception {
        ObjectNode tag = createItem(TAGS, "aa", 9);
        ObjectNode update = object(TAGS.fields().replace("{name}", "aa")).put("groupId", OTHER_GROUP)
                .put("expectedVersion", tag.required("expectedVersion").asLong());

        write(put(ADMIN + "tags/{id}", tag.required("id").asString()), update).andExpect(status().isOk());

        assertThat(stored(TAGS, tag, "sort_order")).isEqualTo(9);
    }

    @Test
    @DisplayName("专区排序须明确指定其所属城市")
    void rejectsForeignCollection() throws Exception {
        ObjectNode collection = createItem(COLLECTIONS, "aa", 9);

        write(patch(ADMIN + COLLECTIONS.order()), batch(COLLECTIONS, collection).put("cityCode", "cq"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("首个标签仅按目标分组追加")
    void appendsTagInTargetGroup() throws Exception {
        ObjectNode other = object(TAGS.fields().replace("{name}", "aa")).put("groupId", OTHER_GROUP).put("sortOrder",
                80);
        write(post(ADMIN + TAGS.resource()), other).andExpect(status().isCreated());

        ObjectNode first = createItem(TAGS, "bb", null);

        assertThat(stored(TAGS, first, "sort_order")).isZero();
    }

    @Test
    @DisplayName("首个专区在当前城市从零追加")
    void appendsCollectionInTargetCity() throws Exception {
        ObjectNode other = object(COLLECTIONS.fields().replace("{name}", "aa")).put("cityCode", "cq").put("sortOrder",
                80);
        write(post(ADMIN + COLLECTIONS.resource()), other).andExpect(status().isCreated());

        ObjectNode first = createItem(COLLECTIONS, "bb", null);

        assertThat(stored(COLLECTIONS, first, "sort_order")).isZero();
    }
}
