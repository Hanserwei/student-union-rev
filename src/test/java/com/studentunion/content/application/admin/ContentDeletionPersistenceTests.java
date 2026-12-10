package com.studentunion.content.application.admin;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.content.application.ContentAudit;
import com.studentunion.content.application.admin.draft.FaqDraft;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@DirtiesContext
@AutoConfigureMockMvc
@WithMockUser(username = "00000000-0000-0000-0000-000000000125", roles = "ADMIN")
@DisplayName("CMS 内容受控删除与审计")
class ContentDeletionPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    private static final String PATH = "/api/v1/admin/content/{resource}/{id}";
    @Autowired
    JdbcClient jdbc;
    @Autowired
    FaqEditor faqs;
    @Autowired
    TransactionTemplate transactions;
    @Autowired
    MockMvc mvc;

    @BeforeEach
    void site() {
        jdbc.sql(
                "INSERT INTO city(code,name,site_domain,enabled) VALUES ('cd','成都','cd.example.org',true) ON CONFLICT DO NOTHING")
                .update();
    }

    @ParameterizedTest
    @CsvSource({"notices,false,NOTICE", "announcements,DRAFT,ANNOUNCEMENT", "announcements,UNPUBLISHED,ANNOUNCEMENT",
            "faqs,DRAFT,FAQ", "faqs,UNPUBLISHED,FAQ", "entertainments,DRAFT,ENTERTAINMENT",
            "entertainments,UNPUBLISHED,ENTERTAINMENT"})
    @DisplayName("停用通知、草稿与下架内容可删除，保留原因、标题、城市及原版本")
    void deletesInactive(String resource, String state, String type) throws Exception {
        UUID id = seed(resource, state);

        remove(resource, id, 2).andExpect(status().isNoContent());

        mvc.perform(get(PATH, resource, id)).andExpect(status().isNotFound());
        assertThat(jdbc.sql("""
                SELECT count(*) FROM admin_audit_log WHERE target_id=? AND action=? AND target_type=?
                   AND city_code='cd' AND reason='重复录入' AND detail_json->>'title'='指南' AND detail_json->>'version'='2'
                """).params(id.toString(), type + "_DELETED", type).query(Integer.class).single()).isOne();
    }

    @ParameterizedTest
    @CsvSource({"notices,true,2", "announcements,PUBLISHED,2", "faqs,PUBLISHED,2", "entertainments,PUBLISHED,2",
            "notices,false,1", "announcements,DRAFT,1", "faqs,DRAFT,1", "entertainments,DRAFT,1"})
    @DisplayName("正在展示或已读版本过期的内容保留原记录且不记成功审计")
    void rejectsActiveOrStale(String resource, String state, long version) throws Exception {
        UUID id = seed(resource, state);

        remove(resource, id, version).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));

        mvc.perform(get(PATH, resource, id)).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=?")
                .param(id.toString()).query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("删除等待另一事务提交修订后返回 409，保留新版本和唯一的编辑审计")
    void concurrentEditWins() throws Exception {
        UUID id = seed("faqs", "DRAFT");
        var deletion = new FutureTask<ResultActions>(() -> remove("faqs", id, 2));
        transactions.executeWithoutResult(transaction -> {
            faqs.edit(id, new FaqDraft("cd", "修订指南", "修订解答", "", List.of(), 0, 2L));
            Thread.startVirtualThread(deletion);

            // 测试库内只有该请求会争用这条草稿；观察到数据库行锁等待后才允许修订提交。
            await().pollInSameThread().atMost(Duration.ofSeconds(10)).until(() -> jdbc.sql("""
                    SELECT EXISTS (SELECT 1 FROM pg_locks waiter WHERE NOT waiter.granted
                                    AND pg_backend_pid() = ANY(pg_blocking_pids(waiter.pid)))
                    """).query(Boolean.class).single());
        });

        deletion.get(10, TimeUnit.SECONDS).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        mvc.perform(get(PATH, "faqs", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(3)).andExpect(jsonPath("$.question").value("修订指南"));
        assertThat(jdbc.sql("SELECT action FROM admin_audit_log WHERE target_id=?")
                .param(id.toString()).query(String.class).list()).containsExactly(ContentAudit.FAQ_UPDATED.code());
    }

    private ResultActions remove(String resource, UUID id, long version) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");
        return mvc.perform(delete(PATH, resource, id).with(user("00000000-0000-0000-0000-000000000125").roles("ADMIN"))
                .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .contentType("application/json").content("""
                        {"expectedVersion":%d,"reason":"重复录入"}
                        """.formatted(version)));
    }

    private UUID seed(String resource, String state) {
        UUID id = UUID.randomUUID();
        String sql = switch (resource) {
            case "notices" -> """
                    INSERT INTO site_notice(id,city_code,title,summary,content,starts_at,enabled,sort_order,version)
                    VALUES (?,'cd','指南','简介','正文',now(),CAST(? AS boolean),0,2)
                    """;
            case "announcements" -> """
                    INSERT INTO announcement(id,city_code,category,title,summary,body,source_name,pinned,pin_order,
                                             publish_status,published_at,version)
                    VALUES (?,'cd','OFFICIAL','指南','简介','正文','编辑',false,0,?,now(),2)
                    """;
            case "faqs" -> """
                    INSERT INTO faq_item(id,city_code,question,answer,sort_order,publish_status,updated_at,version)
                    VALUES (?,'cd','指南','正文',0,?,now(),2)
                    """;
            case "entertainments" -> """
                    INSERT INTO entertainment_post(id,city_code,category,title,summary,body,featured,publish_status,published_at,version)
                    VALUES (?,'cd','VPN','指南','简介','正文',false,?,now(),2)
                    """;
            default -> throw new IllegalArgumentException(resource);
        };
        jdbc.sql(sql).params(id, state).update();
        return id;
    }
}
