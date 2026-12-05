package com.studentunion.content.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.content.application.ContentQueryService;
import com.studentunion.content.application.view.FaqView;
import com.studentunion.content.application.view.NoticeView;
import com.studentunion.content.application.view.editorial.AnnouncementCard;
import com.studentunion.content.application.view.editorial.AnnouncementDetail;
import com.studentunion.content.application.view.editorial.EntertainmentChannel;
import com.studentunion.content.application.view.editorial.EntertainmentDetail;
import com.studentunion.content.domain.EditorialArticle;
import com.studentunion.content.domain.Publication;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.announcement.Announcement;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.content.domain.announcement.AnnouncementLink;
import com.studentunion.content.domain.announcement.AnnouncementRepository;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.content.domain.entertainment.EntertainmentLink;
import com.studentunion.content.domain.entertainment.EntertainmentMedia;
import com.studentunion.content.domain.entertainment.EntertainmentMediaType;
import com.studentunion.content.domain.entertainment.EntertainmentPost;
import com.studentunion.content.domain.entertainment.EntertainmentPostRepository;
import com.studentunion.content.domain.faq.FaqItem;
import com.studentunion.content.domain.faq.FaqItemRepository;
import com.studentunion.content.domain.notice.NoticeLink;
import com.studentunion.content.domain.notice.SiteNotice;
import com.studentunion.content.domain.notice.SiteNoticeRepository;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 先注册容器扩展，让 Spring 在数据库仍在线时完成 Modulith 的关闭查询。
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@Transactional
@ActiveProfiles({"dev", "test"})
@DisplayName("PostgreSQL 内容聚合往返与公开读模型")
class ContentPersistenceTests {
    private static final Instant NOW = Instant.parse("2020-08-01T00:00:00Z");
    private static final CityCode CD = new CityCode("cd");
    private static final CityCode CQ = new CityCode("cq");
    private static final String URL = "https://example.org/guide";
    private static final String GUIDE = "参阅[站点指南](https://example.org/guide)。";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired JdbcClient jdbc;
    @Autowired ContentQueryService content;
    @Autowired BulletinReader bulletins;
    @Autowired AnnouncementReader announcements;
    @Autowired SiteNoticeRepository noticeWrites;
    @Autowired AnnouncementRepository announcementWrites;
    @Autowired FaqItemRepository faqWrites;
    @Autowired EntertainmentPostRepository entertainmentWrites;

    @BeforeEach
    void createCities() {
        jdbc.sql("""
                INSERT INTO city(code, name, site_domain, enabled) VALUES
                  ('cd', '成都', 'cd.example.org', true), ('cq', '重庆', 'cq.example.org', true),
                  ('xx', '停用站', 'xx.example.org', false)
                """).update();
    }

    @Test
    @DisplayName("通知合并全站及本城，按左闭右开区间排除过期、未生效和停用条目")
    void noticeWindow() {
        notice(CD, "生效", NOW, NOW.plusSeconds(1), true, 1);
        notice(null, "长期", NOW.minusSeconds(5), null, true, 0);
        notice(CD, "过期", NOW.minusSeconds(5), NOW, true, 2);
        notice(CD, "未来", NOW.plusSeconds(1), null, true, 2);
        notice(CD, "停用", NOW.minusSeconds(1), null, false, 2);
        notice(CQ, "异地", NOW.minusSeconds(1), null, true, 2);

        List<NoticeView> active = bulletins.active(CD, NOW);

        assertThat(active).extracting(NoticeView::title).containsExactly("长期", "生效");
        assertThat(active.getFirst().links()).extracting("url").containsExactly(URL);
    }

    @Test
    @DisplayName("公告流按置顶、优先级、发布时间、UUID 排序，计数排除越界及未公开条目")
    void announcementFeed() {
        storeAnnouncement(1, null, "全站置顶", true, 1, Publication.startingAt(NOW.minusSeconds(5)));
        storeAnnouncement(2, CD, "优先置顶", true, 0, Publication.startingAt(NOW.minusSeconds(10)));
        storeAnnouncement(3, CD, "较早", false, 0, Publication.startingAt(NOW.minusSeconds(1)));
        storeAnnouncement(4, CD, "并列一", false, 0, Publication.startingAt(NOW));
        storeAnnouncement(5, CD, "并列二", false, 0, Publication.startingAt(NOW));
        storeAnnouncement(6, CQ, "异地", true, 0, Publication.startingAt(NOW));
        storeAnnouncement(7, CD, "草稿", true, 0, Publication.draft());
        storeAnnouncement(8, CD, "未来", false, 0, Publication.startingAt(NOW.plusSeconds(1)));

        PageResult<AnnouncementCard> feed = announcements.feed(CD, NOW, PageQuery.of(1, 2));

        assertThat(feed.totalElements()).isEqualTo(5);
        assertThat(feed.items()).extracting(AnnouncementCard::title).containsExactly("并列二", "并列一");
        assertThat(announcements.feed(CD, NOW, PageQuery.of(0, 2)).items()).extracting(AnnouncementCard::title)
                .containsExactly("优先置顶", "全站置顶");
    }

    @Test
    @DisplayName("公告话题、引用和有序导航可往返写仓储，下架后详情返回未找到")
    void announcementLifecycle() {
        UUID id = storeAnnouncement(1, CD, "编辑稿", false, 0, Publication.startingAt(NOW));
        AnnouncementDetail visible = content.announcement(CD, id);

        assertThat(visible.topics()).containsExactly("每周");
        assertThat(visible.referencedListingCodes()).containsExactly("TEST-1");
        assertThat(visible.externalLinks()).extracting("url").containsExactly(URL);
        assertThatThrownBy(() -> content.announcement(CQ, id)).isInstanceOf(ResourceNotFoundException.class);

        Announcement stored = announcementWrites.findById(id).orElseThrow();
        stored.withdraw();
        announcementWrites.save(stored);

        assertThatThrownBy(() -> content.announcement(CD, id)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("FAQ 按问题和解答收敛，保留全站范围与排序，字面百分号不会扩大查询")
    void faqSearch() {
        faq(null, "积分规则", "说明", 2, PublishStatus.PUBLISHED);
        faq(CD, "如何查询", "查看积分栏目", 1, PublishStatus.PUBLISHED);
        faq(CD, "导航", "首页", 3, PublishStatus.PUBLISHED);
        faq(CQ, "积分", "异地", 0, PublishStatus.PUBLISHED);
        faq(CD, "积分", "草稿", 0, PublishStatus.DRAFT);

        assertThat(content.faqs(CD, " 积分 ")).extracting(FaqView::question).containsExactly("如何查询", "积分规则");
        assertThat(content.faqs(CD, "%")).isEmpty();
        assertThat(content.faqs(CD, null)).hasSize(3);
    }

    @Test
    @DisplayName("分类和独立关键词可用于检索且随问答返回")
    void faqMetadata() {
        faqWrites.save(new FaqItem(UUID.randomUUID(), CD, "如何登录", "官方解答", 1,
                PublishStatus.PUBLISHED, NOW, "账户问题", new String[]{"绑定", "验证"}));

        assertThat(content.faqs(CD, "验证")).singleElement().satisfies(item -> {
            assertThat(item.category()).isEqualTo("账户问题");
            assertThat(item.keywords()).containsExactly("绑定", "验证");
        });
        assertThat(content.faqs(CD, "账户")).hasSize(1);
    }

    @Test
    @DisplayName("精选与普通结果在同城同分类中互斥，详情媒体有序，异地无数据返回空页")
    void entertainmentSelection() {
        UUID id = entertainment(EntertainmentCategory.PRIVATE_CINEMA, true, Publication.startingAt(NOW));
        entertainment(EntertainmentCategory.PRIVATE_CINEMA, false, Publication.startingAt(NOW));
        entertainment(EntertainmentCategory.VPN, false, Publication.startingAt(NOW));
        entertainment(EntertainmentCategory.PRIVATE_CINEMA, false, Publication.draft());

        EntertainmentChannel channel = content.entertainments(CD, EntertainmentCategory.PRIVATE_CINEMA, PageQuery.of(0));
        EntertainmentDetail detail = content.entertainment(CD, id);

        assertThat(channel.categories()).containsExactly(EntertainmentCategory.PRIVATE_CINEMA, EntertainmentCategory.VPN);
        assertThat(channel.featured()).extracting("id").containsExactly(id);
        assertThat(channel.posts().totalElements()).isOne();
        assertThat(channel.posts().items()).extracting("id").doesNotContain(id);
        assertThat(detail.media()).extracting("mediaType")
                .containsExactly(EntertainmentMediaType.VIDEO, EntertainmentMediaType.IMAGE);
        assertThat(detail.externalLinks()).extracting("url").containsExactly(URL);
        assertThat(content.entertainments(CQ, null, PageQuery.of(0)).posts().items()).isEmpty();
        assertThatThrownBy(() -> content.entertainment(CQ, id)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("停用城市也无法读取全站 FAQ")
    void disabledCity() {
        faq(null, "全站问答", "解答", 0, PublishStatus.PUBLISHED);

        assertThatThrownBy(() -> content.faqs(new CityCode("xx"), null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("修订公告回到草稿，原标识及乐观锁版本延续，重新发布后展示 HTTPS Markdown")
    void republishesAnnouncementRevision() {
        UUID id = storeAnnouncement(9, CD, "原稿", true, 0, Publication.startingAt(NOW));
        Announcement original = announcementWrites.findById(id).orElseThrow();
        Long initialVersion = original.version();

        original.reviseArticle(new EditorialArticle("新版", "摘要", GUIDE, null),
                new String[]{"指南"}, new String[0], List.of());
        original.configureCard(AnnouncementCategory.NEWCOMER, null, "新版编辑部", null, false, 0);
        Announcement revised = announcementWrites.save(original);

        assertThat(revised.version()).isGreaterThan(initialVersion);
        assertThat(announcements.feed(CD, NOW, PageQuery.of(0)).items()).isEmpty();

        revised.publish(NOW);
        announcementWrites.save(revised);
        AnnouncementDetail visible = content.announcement(CD, id);

        assertThat(visible.body()).isEqualTo(GUIDE);
        assertThat(visible.sourceName()).isEqualTo("新版编辑部");
        assertThat(visible.pinned()).isFalse();
    }

    @Test
    @DisplayName("修订娱乐文章撤出精选并替换媒体，重新发布后进入普通栏目")
    void republishesEntertainmentRevision() {
        UUID id = entertainment(EntertainmentCategory.VPN, true, Publication.startingAt(NOW));
        EntertainmentPost post = entertainmentWrites.findById(id).orElseThrow();

        post.revise(EntertainmentCategory.PRIVATE_CINEMA, new EditorialArticle("新片", "摘要", GUIDE, null),
                false, List.of(), List.of(new EntertainmentLink("指南", URL)));
        EntertainmentPost revised = entertainmentWrites.save(post);
        assertThat(content.entertainments(CD, null, PageQuery.of(0)).featured()).isEmpty();

        revised.publish(NOW);
        entertainmentWrites.save(revised);
        EntertainmentDetail visible = content.entertainment(CD, id);

        assertThat(visible.body()).isEqualTo(GUIDE);
        assertThat(visible.media()).isEmpty();
        assertThat(visible.category()).isEqualTo(EntertainmentCategory.PRIVATE_CINEMA);
        assertThat(visible.featured()).isFalse();
    }

    @Test
    @DisplayName("修改通知暂停展示，确认新计划后按修订的时间窗重新生效")
    void reactivatesNoticeRevision() {
        UUID id = UUID.randomUUID();
        noticeWrites.save(new SiteNotice(id, CD, "旧通知", "摘要", "正文", NOW, null, true, 1, List.of()));
        SiteNotice notice = noticeWrites.findById(id).orElseThrow();

        notice.revise("新通知", "摘要", GUIDE, List.of(new NoticeLink("指南", URL)));
        notice.reschedule(NOW.plusSeconds(10), null, 0);
        SiteNotice revised = noticeWrites.save(notice);
        assertThat(bulletins.active(CD, NOW.plusSeconds(10))).isEmpty();

        revised.enable();
        noticeWrites.save(revised);

        assertThat(bulletins.active(CD, NOW)).isEmpty();
        assertThat(bulletins.active(CD, NOW.plusSeconds(10))).extracting(NoticeView::content).containsExactly(GUIDE);
    }

    @Test
    @DisplayName("本站封面与缩略图可随公告入库，再从公开详情原样读取")
    void readsManagedPublicCover() {
        String cover = "/api/v1/public/media/content-cover/2026/12/87bec9ad-102a-4f63-8289-da549e5c16af.png";
        UUID id = UUID.randomUUID();
        var article = new EditorialArticle("标题", "摘要", GUIDE, cover);
        announcementWrites.save(new Announcement(id, CD, AnnouncementCategory.OFFICIAL, article,
                cover, "编辑", null, new String[0], new String[0], List.of(), false, 0, Publication.startingAt(NOW)));

        AnnouncementDetail detail = content.announcement(CD, id);

        assertThat(detail.coverUrl()).isEqualTo(cover);
        assertThat(detail.thumbnailUrl()).isEqualTo(cover);
    }

    @Test
    @DisplayName("绕开写仓储导入的无效正文也无法进入公开问答投影")
    void rejectsInvalidImportedBody() {
        faq(CD, "使用帮助", GUIDE, 0, PublishStatus.PUBLISHED);
        jdbc.sql("UPDATE faq_item SET answer = :answer").param("answer", "[帮助](http://example.org/help)").update();

        assertThatThrownBy(() -> content.faqs(CD, null)).isInstanceOf(IllegalArgumentException.class);
    }

    private void notice(@Nullable CityCode city, String title, Instant starts, @Nullable Instant ends, boolean enabled,
            int sortOrder) {
        noticeWrites.save(new SiteNotice(UUID.randomUUID(), city, title, "摘要", "正文", starts, ends, enabled,
                sortOrder, List.of(new NoticeLink("指引", URL))));
    }

    private UUID storeAnnouncement(int index, @Nullable CityCode city, String title, boolean pinned, int order,
            Publication publication) {
        UUID id = new UUID(0, index);
        announcementWrites.save(new Announcement(id, city, AnnouncementCategory.OFFICIAL,
                new EditorialArticle(title, "摘要", "正文", URL), null, "编辑", null, new String[]{"每周"},
                new String[]{"TEST-1"}, List.of(new AnnouncementLink("指引", URL)), pinned, order, publication));
        return id;
    }

    private void faq(@Nullable CityCode city, String question, String answer, int order, PublishStatus state) {
        faqWrites.save(new FaqItem(UUID.randomUUID(), city, question, answer, order, state, NOW, "", new String[0]));
    }

    private UUID entertainment(EntertainmentCategory category, boolean featured, Publication state) {
        UUID id = UUID.randomUUID();
        entertainmentWrites.save(new EntertainmentPost(id, CD, category, new EditorialArticle("标题", "摘要", "正文", URL),
                featured, state, List.of(new EntertainmentMedia(EntertainmentMediaType.VIDEO, URL, null),
                new EntertainmentMedia(EntertainmentMediaType.IMAGE, URL, null)), List.of(new EntertainmentLink("说明", URL))));
        return id;
    }
}
