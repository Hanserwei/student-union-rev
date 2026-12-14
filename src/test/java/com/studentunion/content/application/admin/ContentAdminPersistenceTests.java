package com.studentunion.content.application.admin;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.content.application.ContentQueryService;
import com.studentunion.content.application.admin.draft.AnnouncementDraft;
import com.studentunion.content.application.admin.draft.EntertainmentDraft;
import com.studentunion.content.application.admin.draft.FaqDraft;
import com.studentunion.content.application.admin.draft.NoticeDraft;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.application.admin.view.NoticeScope;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.content.domain.announcement.AnnouncementLink;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.content.domain.entertainment.EntertainmentLink;
import com.studentunion.content.domain.entertainment.EntertainmentMedia;
import com.studentunion.content.domain.entertainment.EntertainmentMediaType;
import com.studentunion.content.domain.notice.NoticeLink;
import com.studentunion.content.infrastructure.admin.AdminAnnouncementReader;
import com.studentunion.content.infrastructure.admin.AdminBulletinReader;
import com.studentunion.content.infrastructure.admin.AdminEntertainmentReader;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@Transactional
@ActiveProfiles("test")
@WithMockUser(username = "00000000-0000-0000-0000-000000000001", roles = "ADMIN")
@DisplayName("CMS 运营读写与数据库版本审计")
class ContentAdminPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private static final CityCode CD = new CityCode("cd");
    private static final String GUIDE = "https://example.org/guide";
    private static final PageQuery PAGE = PageQuery.of(0);

    @Autowired
    JdbcClient jdbc;
    @Autowired
    FaqEditor faqs;
    @Autowired
    AnnouncementEditor announcements;
    @Autowired
    EntertainmentEditor posts;
    @Autowired
    NoticeEditor notices;
    @Autowired
    AdminBulletinReader bulletins;
    @Autowired
    AdminAnnouncementReader announcementReads;
    @Autowired
    AdminEntertainmentReader postReads;
    @Autowired
    ContentQueryService front;

    @BeforeEach
    void createCities() {
        jdbc.sql("""
                INSERT INTO city(code, name, site_domain, enabled)
                VALUES ('cd', '成都', 'cd.example.org', true), ('cq', '重庆', 'cq.example.org', true)
                """).update();
    }

    @Test
    @DisplayName("公告草稿可检索和编辑，预约发布时间约束 C 端生效")
    void schedulesAnnouncement() {
        ContentRevision draft = announcements.create(new AnnouncementDraft("cd", AnnouncementCategory.OFFICIAL,
                "公告", "摘要", "正文", null, null, "编辑", null, List.of("站务"), List.of("CD1"),
                List.of(new AnnouncementLink("说明", GUIDE)), true, 0, null));
        Instant future = Instant.parse("2099-01-01T00:00:00Z");

        ContentRevision published = announcements.publish(draft.id(), "cd", draft.version(), future);

        assertThat(
                announcementReads.list("cd", AnnouncementCategory.OFFICIAL, PublishStatus.PUBLISHED, true, "正文", PAGE)
                        .items())
                .singleElement().satisfies(item -> assertThat(item.publishedAt()).isEqualTo(future));
        assertThat(announcementReads.detail(draft.id()).externalLinks()).extracting("url").containsExactly(GUIDE);
        assertThat(front.announcements(CD, PAGE).items()).isEmpty();
        assertThat(published.version()).isGreaterThan(draft.version());
        assertThatThrownBy(() -> announcements.unpublish(draft.id(), "cd", draft.version()))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("通知条按全站或分城及当前有效性分页，导航顺序维持编辑顺序")
    void filtersNoticeScopeAndWindow() {
        notices.create(new NoticeDraft(null, "全站", "摘要", "正文", Instant.EPOCH, null, true, 0,
                List.of(new NoticeLink("说明", GUIDE)), null));
        notices.create(new NoticeDraft("cq", "重庆", "摘要", "正文", Instant.EPOCH, null, false, 0, List.of(), null));

        assertThat(bulletins.notices(NoticeScope.GLOBAL, null, true, true, PAGE).items()).singleElement()
                .satisfies(item -> assertThat(item.links()).extracting("url").containsExactly(GUIDE));
        assertThat(bulletins.notices(NoticeScope.CITY, "cq", false, false, PAGE).items()).extracting("title")
                .containsExactly("重庆");
    }

    @Test
    @DisplayName("问答整包修订替换关键词并返回草稿，带旧版本的发布不能覆盖新答案")
    void revisesFaq() {
        ContentRevision draft = faqs.create(new FaqDraft("cd", "原问题", "原答案", "", List.of(), 0, null));
        ContentRevision published = faqs.publish(draft.id(), "cd", draft.version());
        ContentRevision revised = faqs.edit(draft.id(), new FaqDraft("cd", "新问题", "新答案", "站务",
                List.of("指引"), 1, published.version()));

        assertThat(bulletins.faqs("cd", "站务", PublishStatus.DRAFT, "指引", PAGE).items()).singleElement()
                .satisfies(item -> {
                    assertThat(item.version()).isEqualTo(revised.version());
                    assertThat(item.question()).isEqualTo("新问题");
                    assertThat(item.updatedAt()).isAfter(Instant.EPOCH);
                });
        assertThat(front.faqs(CD, null)).isEmpty();
        assertThatThrownBy(() -> faqs.publish(draft.id(), "cd", published.version()))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("娱乐稿件可在后台读取媒体和外链，显式异城操作无权修改原稿")
    void retrievesEditorialMedia() {
        ContentRevision draft = posts.create(new EntertainmentDraft("cd", EntertainmentCategory.VPN,
                "专栏", "摘要", "正文", null, true,
                List.of(new EntertainmentMedia(EntertainmentMediaType.IMAGE, GUIDE, null)),
                List.of(new EntertainmentLink("说明", GUIDE)), null));

        assertThat(postReads.list(null, EntertainmentCategory.VPN, PublishStatus.DRAFT, true, "正文", PAGE).items())
                .extracting("id").containsExactly(draft.id());
        assertThat(postReads.detail(draft.id()).media()).extracting("url").containsExactly(GUIDE);
        assertThatThrownBy(() -> posts.publish(draft.id(), "cq", draft.version(), null))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
