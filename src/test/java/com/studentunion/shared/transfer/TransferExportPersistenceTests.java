package com.studentunion.shared.transfer;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.fesod.sheet.FesodSheet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.JsonNode;

import com.studentunion.shared.export.AdminExportResponses;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Sql(scripts = {"/transfer/audit.sql", "/dashboard/users.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@DisplayName("真实 PostgreSQL 异步导出与附件放行")
class TransferExportPersistenceTests extends TransferHttpFixture {
    @ParameterizedTest
    @CsvSource({"CURSOR,XLSX", "KEYSET,CSV"})
    @DisplayName("两种策略在相同时间戳跨越分页边界时仍完整导出 5003 条，并按 UUID 保持全序")
    void preservesEveryRow(String strategy, String format) throws Exception {
        UUID id = submit(export("audit-logs", format, strategy).put("from", "2020-01-01T00:00:00Z").put("to",
                "2020-01-02T00:00:00Z"));

        JsonNode view = finished(id);
        assertThat(view.required("status").asString()).isEqualTo("SUCCEEDED");
        assertThat(view.required("processedRows").asLong()).isEqualTo(5003);
        assertThat(view.required("totalRows").asLong()).isEqualTo(5003);
        byte[] file = mvc.perform(get(JOBS + "/" + id + "/result")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn().getResponse().getContentAsByteArray();

        List<String> ids = format.equals("CSV") ? csvIds(file) : workbookIds(file);
        assertThat(ids).containsExactlyElementsOf(jdbc.sql("""
                SELECT id::text FROM admin_audit_log WHERE module = 'transfer-fixture' ORDER BY occurred_at DESC, id DESC
                """).query(String.class).list());
        assertThat(view.required("fileSizeBytes").asLong()).isEqualTo(file.length);
        assertThat(jdbc
                .sql("SELECT trace_id FROM admin_audit_log WHERE action = 'DATA_EXPORT_SUBMITTED' AND target_id = ?")
                .param(id.toString()).query(String.class).single()).isEqualTo(view.required("traceId").asString());
    }

    @Test
    @DisplayName("身份模块注册的会员数据集只发布白名单列")
    void usersProjection() throws Exception {
        UUID id = submit(export("users", "CSV", "KEYSET"));
        assertThat(finished(id).required("processedRows").asInt()).isEqualTo(3);
        String csv = mvc.perform(get(JOBS + "/" + id + "/result"))
                .andExpect(content().contentTypeCompatibleWith(AdminExportResponses.CSV))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv.lines().findFirst())
                .contains("\uFEFFuser_id,username,display_name,status,roles,telegram_bound,version,created_at_utc");
    }

    private static List<String> csvIds(byte[] file) {
        return new String(file, StandardCharsets.UTF_8).lines().skip(1).map(row -> row.substring(0, row.indexOf(',')))
                .toList();
    }

    private static List<String> workbookIds(byte[] file) {
        List<String> ids = new ArrayList<>();
        for (int sheet = 0; sheet < 5; sheet++) {
            List<Map<Integer, String>> rows = FesodSheet.read(new ByteArrayInputStream(file)).headRowNumber(0)
                    .sheet(sheet).doReadSync();
            assertThat(rows.getFirst().values()).contains("id", "occurred_at_utc").doesNotContain("reason",
                    "detail_json");
            ids.addAll(rows.stream().skip(1).map(row -> row.get(0)).toList());
        }
        return ids;
    }
}
