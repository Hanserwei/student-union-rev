package com.studentunion.content.application.admin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.content.application.ContentAudit;
import com.studentunion.content.application.ContentQueryService;
import com.studentunion.content.application.admin.draft.AnnouncementDraft;
import com.studentunion.content.application.admin.draft.EntertainmentDraft;
import com.studentunion.content.application.admin.draft.FaqDraft;
import com.studentunion.content.application.admin.draft.NoticeDraft;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.application.view.editorial.AnnouncementDetail;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.content.domain.notice.NoticeLink;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(username = "00000000-0000-0000-0000-000000000125", roles = "ADMIN")
@DisplayName("CMS 草稿预编辑、深链接和轻量置顶")
class ContentMaintenancePersistenceTests {
    private static final String ROOT = "/api/v1/admin/content/";
    private static final Instant PUBLISHED = Instant.parse("2026-01-01T00:00:00Z");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    JdbcClient jdbc;
    @Autowired
    FaqEditor faqs;
    @Autowired
    AnnouncementEditor announcements;
    @Autowired
    NoticeEditor notices;
    @Autowired
    EntertainmentEditor entertainments;
    @Autowired
    ContentQueryService front;
    @Autowired
    MockMvc mvc;

    @BeforeEach
    void sites() {
        jdbc.sql("""
                INSERT INTO city(code, name, site_domain, enabled)
                VALUES ('cd','成都','cd.example.org',true), ('off','预备站','off.example.org',false)
                """).update();
    }

    @Test
    @DisplayName("停用城市可创建和修订草稿，问答详情返回新内容及版本")
    void preEditDisabledCity() throws Exception {
        ContentRevision created = faqs.create(new FaqDraft("off", "原问题", "原答案", "", List.of(), 0, null));
        ContentRevision revised = faqs.edit(created.id(), new FaqDraft("off", "新问题", "新答案", "站务",
                List.of("站点"), 1, created.version()));

        mvc.perform(get(ROOT + "faqs/{id}", created.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cityCode").value("off"))
                .andExpect(jsonPath("$.answer").value("新答案"))
                .andExpect(jsonPath("$.keywords[0]").value("站点"))
                .andExpect(jsonPath("$.publishStatus").value("DRAFT"))
                .andExpect(jsonPath("$.version").value(revised.version()));
    }

    @Test
    @DisplayName("停用城市已经备妥并发布的内容仍不可从 C 端读取")
    void hiddenUntilCityEnabled() {
        ContentRevision created = faqs.create(new FaqDraft("off", "问题", "答案", "", List.of(), 0, null));
        faqs.publish(created.id(), "off", created.version());

        assertThatThrownBy(() -> front.faqs(new CityCode("off"), null)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("预编辑仍须核对城市存在")
    void requiresExistingCity() {
        var draft = new FaqDraft("unknown", "问题", "答案", "", List.of(), 0, null);

        assertThatThrownBy(() -> faqs.create(draft)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("通知详情可重取停用通知的版本和原顺序的多个导航链接")
    void readNotice() throws Exception {
        ContentRevision notice = notices.create(new NoticeDraft("off", "上线指引", "摘要", "准备中",
                Instant.EPOCH, null, false, 0, List.of(new NoticeLink("简介", "https://example.org/intro"),
                        new NoticeLink("说明", "https://example.org/guide")),
                null));

        mvc.perform(get(ROOT + "notices/{id}", notice.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.content").value("准备中"))
                .andExpect(jsonPath("$.links[0].label").value("简介"))
                .andExpect(jsonPath("$.links[1].url").value("https://example.org/guide"))
                .andExpect(jsonPath("$.version").value(notice.version()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"notices", "faqs"})
    @DisplayName("深链接目标不存在时返回 404")
    void missingDetail(String resource) throws Exception {
        mvc.perform(get(ROOT + "{resource}/{id}", resource, UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("轻量置顶保留原发布时间与 C 端可见性，同时增加版本并写入审计")
    void repinPublished() throws Exception {
        ContentRevision published = publishAnnouncement();
        Cookie csrf = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");

        mvc.perform(patch(ROOT + "announcements/{id}/pin", published.id()).cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).contentType("application/json")
                .content("""
                                {"pinned":true,"pinOrder":2,"cityCode":"cd","expectedVersion":%d}
                                """.formatted(published.version())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(published.version() + 1));

        AnnouncementDetail detail = front.announcement(new CityCode("cd"), published.id());
        assertThat(detail.pinned()).isTrue();
        assertThat(detail.pinOrder()).isEqualTo(2);
        assertThat(detail.publishedAt()).isEqualTo(PUBLISHED);
        assertThat(jdbc.sql("""
                SELECT detail_json->>'version' FROM admin_audit_log
                 WHERE action=? AND target_id=? AND city_code='cd'
                """)
                .params(ContentAudit.ANNOUNCEMENT_REPINNED.code(), published.id().toString()).query(Long.class)
                .single()).isEqualTo(published.version() + 1);
    }

    @Test
    @DisplayName("旧版本置顶返回 409，原有顺序继续生效")
    void rejectsStaleRepin() throws Exception {
        ContentRevision published = publishAnnouncement();
        Cookie csrf = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");

        mvc.perform(patch(ROOT + "announcements/{id}/pin", published.id()).cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).contentType("application/json")
                .content("""
                                {"pinned":true,"pinOrder":2,"expectedVersion":%d}
                                """.formatted(published.version() - 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        assertThat(front.announcement(new CityCode("cd"), published.id()).pinned()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("精选与取消精选都保留发布状态和时间，成功动作包含操作人与新版本")
    void featurePublished(boolean featured) throws Exception {
        ContentRevision created = entertainments.create(new EntertainmentDraft("cd", EntertainmentCategory.VPN,
                "指南", "简介", "正文", null, !featured, List.of(), List.of(), null));
        ContentRevision published = entertainments.publish(created.id(), "cd", created.version(), PUBLISHED);
        Cookie csrf = CsrfTestTokens.issue(mvc, "/api/v1/public/ping");

        mvc.perform(patch(ROOT + "entertainments/{id}/featured", created.id()).cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).contentType("application/json")
                .content("""
                                {"featured":%s,"expectedVersion":%d}
                                """.formatted(featured, published.version())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(published.version() + 1));

        assertThat(jdbc.sql("""
                SELECT featured FROM entertainment_post WHERE id=? AND publish_status='PUBLISHED'
                   AND published_at=TIMESTAMPTZ '2026-01-01 00:00:00Z'
                """).param(created.id()).query(Boolean.class).single()).isEqualTo(featured);
        assertThat(jdbc.sql("""
                SELECT detail_json->>'version' FROM admin_audit_log WHERE target_id=? AND action=?
                """).params(created.id().toString(),
                featured ? ContentAudit.ENTERTAINMENT_FEATURED.code() : ContentAudit.ENTERTAINMENT_UNFEATURED.code())
                .query(Long.class).single()).isEqualTo(published.version() + 1);
    }

    private ContentRevision publishAnnouncement() {
        ContentRevision created = announcements.create(new AnnouncementDraft("cd", AnnouncementCategory.OFFICIAL,
                "通知", "摘要", "指引", null, null, "编辑组", null, List.of(), List.of(), List.of(),
                false, 0, null));
        return announcements.publish(created.id(), "cd", created.version(), PUBLISHED);
    }
}
