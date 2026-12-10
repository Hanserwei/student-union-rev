package com.studentunion;

import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.jdbc.Sql;

import com.studentunion.shared.export.AdminExportResponses;
import com.studentunion.shared.web.testsupport.AdminWriteHttp;

import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static com.studentunion.shared.web.trace.RequestIdFilter.REQUEST_ID_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Sql(scripts = {"/catalog/discovery.sql", "/dashboard/users.sql",
        "/export/admin-ledgers.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@DisplayName("管理员从真实 PostgreSQL 下载筛选后的白名单数据")
class AdminCsvExportPersistenceTests extends AdminWriteHttp {
    static Stream<Arguments> filteredDownloads() {
        return Stream.of(
                Arguments.of("audit-logs/export?action=EXPORT_FIXTURE&module=media&cityCode=cd&targetId=job-1"
                        + "&from=2026-04-01T00:00:00Z&to=2026-04-01T01:00:00Z", "audit-logs",
                        "id,actor_user_id,actor_roles,module,action,target_type,target_id,city_code,trace_id,occurred_at_utc",
                        ",job-1,cd,trace-0,2026-04-01T00:00:00Z"),
                Arguments.of("media/audit-logs/export?cityCode=cd&action=READ_CONTENT&granted=false"
                        + "&assetId=40000000-0000-0000-0000-000000000001", "media-audit-logs",
                        "id,asset_id,report_id,actor_user_id,actor_roles,city_code,action,granted,trace_id,occurred_at_utc",
                        ",REVIEWER,cd,READ_CONTENT,false,access-false,2026-04-01T00:00:00Z"),
                Arguments.of("referrals/export?q=INV1&status=QUALIFIED", "referrals",
                        "id,inviter_user_id,inviter_username,inviter_display_name,invitee_user_id,invitee_username,"
                                + "invitee_display_name,status,created_at_utc,qualified_at_utc",
                        ",carol,丙,QUALIFIED,"),
                Arguments.of("auctions/qualifications/export?q=CaRoL&qualificationCode=SAPPER",
                        "auction-qualifications",
                        "id,auction_id,auction_title,user_id,username,display_name,qualification_code,qualification_name,granted_at_utc",
                        ",carol,丙,SAPPER,工兵,2026-03-02T00:00:00Z"),
                Arguments.of("incentives/rankings/2026-03-04/export?q=ALi", "rankings-2026-03-04",
                        "stat_date_utc,user_id,username,rank_position,message_count,reward_points", ",alice,2,7,0"),
                Arguments.of("incentives/rankings/2026-03-03/export?q=bOb", "rankings-2026-03-03",
                        "stat_date_utc,user_id,username,rank_position,message_count,reward_points", ",bobby,1,42,100"),
                Arguments.of(
                        "users/export?status=ACTIVE&role=REVIEWER&reviewCityCode=cd&telegramBound=true&q=9381514567",
                        "users",
                        "user_id,username,display_name,status,roles,telegram_bound,version,created_at_utc",
                        ",alice,'=公式,ACTIVE,\"ADMIN,MEMBER,REVIEWER\",true,0,2026-03-01T00:00:00Z"),
                Arguments.of("listings/export?cityCode=cd&publishStatus=PUBLISHED&complianceStatus=VERIFIED"
                        + "&availabilityStatus=OPEN&q=青竹", "listings",
                        "id,city_code,district_id,display_code,stage_name,availability_status,publish_status,"
                                + "compliance_status,modified_at_utc,version",
                        ",A1,青竹,OPEN,PUBLISHED,VERIFIED,"));
    }

    @ParameterizedTest
    @MethodSource("filteredDownloads")
    @DisplayName("每份附件只含筛选命中的白名单列与 UTC 时间，实际行数按请求号留痕")
    void downloadsAndAudits(String path, String dataset, String headers, String data) throws Exception {
        MockHttpServletResponse response = mvc
                .perform(get(ADMIN + path).accept("text/csv").header(CITY_HEADER, "INVALID"))
                .andExpect(status().isOk()).andExpect(content().contentType("text/csv;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + dataset + ".csv\""))
                .andReturn().getResponse();

        String csv = response.getContentAsString(StandardCharsets.UTF_8);
        String[] lines = csv.split("\r\n", -1);
        assertThat(lines).hasSize(3);
        assertThat(lines[0]).isEqualTo("\uFEFF" + headers);
        assertThat(lines[1]).contains(data);
        assertThat(lines[2]).isEmpty();
        assertThat(csv).doesNotContain("non-exportable", "9381514567", "INV1", "fixture-reviewer",
                "a".repeat(64), "b".repeat(64));
        assertThat(jdbc.sql("""
                SELECT detail_json = '{"format":"csv","exportedCount":1}'::jsonb
                FROM admin_audit_log WHERE trace_id=? AND target_id=? AND action=? AND target_type='CSV_EXPORT'
                  AND actor_user_id='00000000-0000-0000-0000-000000000001'
                """)
                .params(response.getHeader(REQUEST_ID_HEADER), dataset, AdminExportResponses.AUDIT_ACTION)
                .query(Boolean.class).list()).containsExactly(true);
    }

    @Test
    @DisplayName("没有匹配记录时只下载表头，并记录零条")
    void emptySnapshot() throws Exception {
        MockHttpServletResponse response = mvc
                .perform(get(ADMIN + "users/export").param("format", "csv").param("q", "无人匹配"))
                .andExpect(status().isOk()).andReturn().getResponse();

        assertThat(response.getContentAsString(StandardCharsets.UTF_8).lines()).hasSize(1);
        assertThat(jdbc.sql("""
                SELECT detail_json->>'exportedCount' FROM admin_audit_log WHERE trace_id=? AND action=?
                """)
                .params(response.getHeader(REQUEST_ID_HEADER), AdminExportResponses.AUDIT_ACTION).query(String.class)
                .list()).containsExactly("0");
    }

    @Test
    @DisplayName("匹配一万零一条时整次返回 400 BUSINESS_ERROR，没有部分 CSV 或成功审计")
    void rejectsOversizedSnapshot() throws Exception {
        jdbc.sql("""
                INSERT INTO admin_audit_log(id, actor_user_id, actor_roles, module, action, target_type,
                                            target_id, trace_id, occurred_at)
                SELECT gen_random_uuid(), gen_random_uuid(), ARRAY['ADMIN'], 'export-limit', 'CAPACITY', 'JOB',
                       n::text, gen_random_uuid()::text, now() FROM generate_series(1, 10001) n
                """).update();

        MockHttpServletResponse response = mvc.perform(get(ADMIN + "audit-logs/export")
                .param("module", "export-limit").accept("text/csv"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("BUSINESS_ERROR"))
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION)).andReturn().getResponse();

        assertThat(response.getContentAsString(StandardCharsets.UTF_8)).contains("10,000", "缩小筛选范围", "异步导出任务")
                .doesNotContain("\uFEFF");
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE trace_id=?")
                .param(response.getHeader(REQUEST_ID_HEADER)).query(Long.class).single()).isZero();
    }
}
