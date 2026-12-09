package com.studentunion.shared.order.testsupport;

import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.shared.web.testsupport.AdminWriteHttp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 对各模块提供的资源样本逐个执行相同的 HTTP 与持久化断言。测试本身不包事务。 */
public abstract class OrderEndpointContract extends AdminWriteHttp {

    @ParameterizedTest @MethodSource("endpoints")
    @DisplayName("同批两项各自递增版本，审计记录实际提交的数量和明细")
    protected void commitsReorder(OrderEndpoint endpoint) throws Exception {
        ObjectNode first = createItem(endpoint, "aa", 12);
        ObjectNode second = createItem(endpoint, "bb", 30);
        ObjectNode batch = batch(endpoint, first.put("sortOrder", 8), second.put("sortOrder", 2));

        JsonNode result = body(write(patch(ADMIN + endpoint.order()), batch).andExpect(status().isOk()));

        for (ObjectNode item : List.of(first, second)) {
            String id = item.required(endpoint.key()).asString();
            long version = item.required("expectedVersion").asLong() + 1;
            assertThat(result.valueStream().filter(row -> row.required(endpoint.key()).asString().equals(id)))
                    .singleElement().satisfies(row -> assertThat(row.required("version").asLong()).isEqualTo(version));
            assertThat(stored(endpoint, item, endpoint.orderColumn())).isEqualTo(item.required("sortOrder").asInt());
            assertThat(stored(endpoint, item, "version")).isEqualTo(version);
        }
        JsonNode audit = json.readTree(jdbc.sql("SELECT detail_json::text FROM admin_audit_log WHERE action=?")
                .param(endpoint.action()).query(String.class).single());
        assertThat(audit.required("reorderedCount").asInt()).isEqualTo(2);
        assertThat(audit.required("orders")).isEqualTo(json.readTree(json.writeValueAsBytes(batch.required("items"))));
    }

    @ParameterizedTest @MethodSource("endpoints")
    @DisplayName("后一项的版本过期时，先写入的项与本批审计全部回滚")
    protected void rollsBackStaleBatch(OrderEndpoint endpoint) throws Exception {
        ObjectNode a = createItem(endpoint, "aa", 4);
        ObjectNode b = createItem(endpoint, "bb", 4);
        // 刻意让过期版本出现在实际写锁顺序的末尾，能检出逐条单独提交的实现。
        ObjectNode last = laterKey(endpoint, a, b);
        last.put("expectedVersion", 99);
        ObjectNode batch = batch(endpoint, a.put("sortOrder", 1), b.put("sortOrder", 2));

        write(patch(ADMIN + endpoint.order()), batch).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        for (ObjectNode item : List.of(a, b)) {
            assertThat(stored(endpoint, item, endpoint.orderColumn())).isEqualTo(4);
            assertThat(stored(endpoint, item, "version")).isZero();
        }
        assertThat(auditCount(endpoint)).isZero();
    }

    @ParameterizedTest @MethodSource("endpoints")
    @DisplayName("重复标识即使指定不同序号也返回 400")
    protected void rejectsDuplicate(OrderEndpoint endpoint) throws Exception {
        ObjectNode item = createItem(endpoint, "aa", 4);
        ObjectNode batch = batch(endpoint, item, item.deepCopy().put("sortOrder", 7));

        write(patch(ADMIN + endpoint.order()), batch).andExpect(status().isBadRequest());

        assertThat(auditCount(endpoint)).isZero();
    }

    @ParameterizedTest @MethodSource("endpoints")
    @DisplayName("批次中找不到一个目标时返回 404，现有记录保持原版本")
    protected void rejectsUnknownItem(OrderEndpoint endpoint) throws Exception {
        ObjectNode item = createItem(endpoint, "aa", 4);
        ObjectNode missing = item.deepCopy().put(endpoint.key(), endpoint.key().equals("code") ? "absent" : UUID.randomUUID().toString());

        write(patch(ADMIN + endpoint.order()), batch(endpoint, item, missing)).andExpect(status().isNotFound());

        assertThat(stored(endpoint, item, "version")).isZero();
        assertThat(auditCount(endpoint)).isZero();
    }

    @ParameterizedTest @MethodSource("endpoints")
    @DisplayName("省略创建序号时追加在最大值后，普通公告默认未置顶且序号为零")
    protected void defaultOnCreation(OrderEndpoint endpoint) throws Exception {
        createItem(endpoint, "aa", 23);

        ObjectNode created = createItem(endpoint, "bb", null);

        if (endpoint.table().equals("announcement")) {
            assertThat(stored(endpoint, created, "pin_order")).isZero();
            assertThat(stored(endpoint, created, "pinned::int")).isZero();
        } else {
            assertThat(stored(endpoint, created, "sort_order")).isEqualTo(24);
        }
    }

    @ParameterizedTest @MethodSource("endpoints")
    @DisplayName("整包编辑省略展示字段时保留既有排序与公告置顶标记")
    protected void defaultOnEdit(OrderEndpoint endpoint) throws Exception {
        ObjectNode item = createItem(endpoint, "aa", 23);
        ObjectNode edit = object(endpoint.fields().replace("{name}", "aa"))
                .put("expectedVersion", item.required("expectedVersion").asLong());
        if (endpoint.table().equals("city") || endpoint.table().equals("district")) edit.remove("code");
        if (endpoint.table().equals("city")) edit.remove("enabled");

        write(put(ADMIN + endpoint.resource() + "/" + item.required(endpoint.key()).asString()), edit)
                .andExpect(status().isOk());

        assertThat(stored(endpoint, item, endpoint.orderColumn())).isEqualTo(23);
        if (endpoint.table().equals("announcement")) assertThat(stored(endpoint, item, "pinned::int")).isOne();
    }

    /** 建立一项真实管理资源，并把返回的标识与版本映射为批量排序命令。 */
    protected ObjectNode createItem(OrderEndpoint endpoint, String name, @Nullable Integer order) throws Exception {
        ObjectNode fields = object(endpoint.fields().replace("{name}", name));
        if (order != null) {
            if (endpoint.table().equals("announcement")) fields.put("pinned", true).put("pinOrder", order);
            else fields.put("sortOrder", order);
        }
        JsonNode row = body(write(post(ADMIN + endpoint.resource()), fields).andExpect(status().isCreated()));
        return json.createObjectNode().put(endpoint.key(), row.required(endpoint.key()).asString())
                .put("expectedVersion", row.required("version").asLong()).put("sortOrder", 0);
    }

    /** 将测试项与该端点明确要求的城市条件合并。 */
    protected ObjectNode batch(OrderEndpoint endpoint, ObjectNode... items) {
        ObjectNode request = object(endpoint.scope());
        request.putArray("items").addAll(List.of(items));
        return request;
    }

    /** 独立读连接直接核实命令提交后的数据库值。 */
    protected long stored(OrderEndpoint endpoint, ObjectNode item, String column) {
        String id = item.required(endpoint.key()).asString();
        return jdbc.sql("SELECT " + column + " FROM " + endpoint.table() + " WHERE " + endpoint.key() + " = ?")
                .param(endpoint.databaseKey(id)).query(Long.class).single();
    }

    private ObjectNode laterKey(OrderEndpoint endpoint, ObjectNode a, ObjectNode b) {
        String left = a.required(endpoint.key()).asString();
        String right = b.required(endpoint.key()).asString();
        int comparison = endpoint.key().equals("code") ? left.compareTo(right) : UUID.fromString(left).compareTo(UUID.fromString(right));
        return comparison > 0 ? a : b;
    }

    private long auditCount(OrderEndpoint endpoint) {
        return jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE action=?").param(endpoint.action()).query(Long.class).single();
    }
}
