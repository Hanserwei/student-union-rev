package com.studentunion;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;

import org.apache.fesod.sheet.FesodSheet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;

import com.studentunion.shared.export.AdminExportResponses;
import com.studentunion.shared.web.testsupport.AdminWriteHttp;

import static com.studentunion.shared.web.trace.RequestIdFilter.REQUEST_ID_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {"app.export.sync-max-rows=2", "app.export.max-rows-per-sheet=2"})
@Sql(scripts = {"/catalog/discovery.sql", "/dashboard/users.sql",
        "/export/admin-ledgers.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@DisplayName("从 PostgreSQL 白名单投影下载工作簿")
class AdminXlsxExportPersistenceTests extends AdminWriteHttp {
    @Test
    @DisplayName("恰好达到同步上限时可下载两张表，白名单列、UTC 时刻与净化后的文本可完整回读")
    void downloadsFilteredWorkbook() throws Exception {
        MockHttpServletResponse response = mvc.perform(get(ADMIN + "users/export").param("status", "ACTIVE")
                .param("format", "xlsx").accept(AdminExportResponses.XLSX))
                .andExpect(status().isOk()).andExpect(content().contentType(AdminExportResponses.XLSX))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"users.xlsx\""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn().getResponse();

        List<Map<Integer, String>> first = readSheet(response, "Sheet1");
        List<Map<Integer, String>> second = readSheet(response, "Sheet2");
        assertThat(first).hasSize(2);
        assertThat(second).hasSize(2);
        assertThat(first.getFirst().values()).containsExactly("user_id", "username", "display_name", "status",
                "roles", "telegram_bound", "version", "created_at_utc");
        assertThat(second.getFirst()).isEqualTo(first.getFirst());
        assertThat(first.getLast()).containsEntry(1, "carol").containsEntry(7, "2026-03-03T23:00:00Z");
        assertThat(second.getLast()).containsEntry(1, "alice").containsEntry(2, "'=公式")
                .containsEntry(4, "ADMIN,MEMBER,REVIEWER").containsEntry(7, "2026-03-01T00:00:00Z");
        assertThat(jdbc.sql("""
                SELECT detail_json = '{"format":"xlsx","exportedCount":2}'::jsonb FROM admin_audit_log
                WHERE trace_id=? AND action=? AND target_type='CSV_EXPORT' AND target_id='users'
                  AND actor_user_id='00000000-0000-0000-0000-000000000001'
                """).params(response.getHeader(REQUEST_ID_HEADER), AdminExportResponses.AUDIT_ACTION)
                .query(Boolean.class).list()).containsExactly(true);
    }

    @Test
    @DisplayName("超过配置的同步上限时仅返回 RFC 9457 错误，且没有放行审计")
    void rejectsOversizedWorkbook() throws Exception {
        MockHttpServletResponse response = mvc.perform(get(ADMIN + "users/export").param("format", "xlsx")
                .accept(AdminExportResponses.XLSX))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("BUSINESS_ERROR"))
                .andExpect(jsonPath("$.detail", containsString("最多 2 行")))
                .andExpect(jsonPath("$.detail", containsString("异步导出任务")))
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION))
                .andReturn().getResponse();

        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE trace_id=?")
                .param(response.getHeader(REQUEST_ID_HEADER)).query(Long.class).single()).isZero();
    }

    private static List<Map<Integer, String>> readSheet(MockHttpServletResponse response, String name) {
        return FesodSheet.read(new ByteArrayInputStream(response.getContentAsByteArray())).autoTrim(false)
                .headRowNumber(0).sheet(name).doReadSync();
    }
}
