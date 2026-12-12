package com.studentunion.content.api.config;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationAdvisorProxyFactory;
import org.springframework.security.core.context.SecurityContextHolder;

import com.studentunion.content.api.ContentChangeSnapshot;
import com.studentunion.content.api.ContentItemBrief;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.content.api.ContentStatsSnapshot;
import com.studentunion.content.application.admin.AnnouncementEditor;
import com.studentunion.content.application.admin.EntertainmentEditor;
import com.studentunion.content.application.admin.NoticeEditor;
import com.studentunion.content.application.admin.NoticeScope;
import com.studentunion.content.application.admin.view.AdminAnnouncementCard;
import com.studentunion.content.application.admin.view.AdminContentStats;
import com.studentunion.content.application.admin.view.AdminEntertainmentCard;
import com.studentunion.content.application.admin.view.AdminNotice;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.content.infrastructure.admin.AdminAnnouncementReader;
import com.studentunion.content.infrastructure.admin.AdminBulletinReader;
import com.studentunion.content.infrastructure.admin.AdminEntertainmentReader;
import com.studentunion.content.infrastructure.admin.ContentStatsReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("内容运营端口")
class ContentOpsAdapterTests {
    private static final UUID ID = UUID.randomUUID();
    private static final CityCode CITY = new CityCode("cd");
    private static final PageQuery PAGE = PageQuery.of(2, 5);
    private static final ContentRevision SAVED = new ContentRevision(ID, 9);
    private static final ContentChangeSnapshot RECEIPT = new ContentChangeSnapshot(ID, 9);

    private final ContentStatsReader stats = mock(ContentStatsReader.class);
    private final AdminBulletinReader bulletins = mock(AdminBulletinReader.class);
    private final AdminAnnouncementReader announcements = mock(AdminAnnouncementReader.class);
    private final AdminEntertainmentReader entertainments = mock(AdminEntertainmentReader.class);
    private final NoticeEditor noticeEditor = mock(NoticeEditor.class);
    private final AnnouncementEditor announcementEditor = mock(AnnouncementEditor.class);
    private final EntertainmentEditor entertainmentEditor = mock(EntertainmentEditor.class);
    private final ContentOpsPort port = AuthorizationAdvisorProxyFactory.withDefaults().proxy(
            new ContentOpsConfig().contentOpsPort(stats, bulletins, announcements, entertainments,
                    noticeEditor, announcementEditor, entertainmentEditor));

    @BeforeEach
    void authenticateAdmin() {
        authenticate(ActorRole.ADMIN);
    }

    @AfterEach
    void clearActor() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("仅有审核权限的操作者无法经端口发布公告")
    void deniesReviewer() {
        authenticate(ActorRole.REVIEWER);

        assertThatThrownBy(() -> port.publishAnnouncement(ID, "cd", 5)).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(announcementEditor);
    }

    @Nested
    @DisplayName("工作台计数与列表摘要")
    class Queries {
        @Test
        @DisplayName("按指定城市读取五项工作台统计")
        void readsStats() {
            when(stats.stats(CITY)).thenReturn(new AdminContentStats(1, 2, 3, 4, 5));

            assertThat(port.stats(CITY)).isEqualTo(new ContentStatsSnapshot(1, 2, 3, 4, 5));
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "cd")
        @DisplayName("通知按显式城市或全部范围查询，保留停用状态与原分页信息")
        void listsNotices(@Nullable String cityCode) {
            CityCode city = cityCode == null ? null : new CityCode(cityCode);
            var notice = new AdminNotice(ID, cityCode, "站务", "摘要", "正文", Instant.EPOCH, null,
                    false, 2, List.of(), 5);
            when(bulletins.notices(NoticeScope.ALL, cityCode, null, null, PAGE))
                    .thenReturn(new PageResult<>(List.of(notice), PAGE, 11));

            PageResult<ContentItemBrief> result = port.listNotices(city, PAGE);

            var brief = new ContentItemBrief(ID, cityCode, "站务", false, null, null, null, 5);
            assertThat(result).isEqualTo(new PageResult<>(List.of(brief), PAGE, 11));
        }

        @Test
        @DisplayName("全站公告列表保留草稿的空城市、置顶状态与版本")
        void listsAnnouncements() {
            var card = new AdminAnnouncementCard(ID, null, AnnouncementCategory.OFFICIAL,
                    "公告", "摘要", null, "编辑", null,
                    true, 3, PublishStatus.DRAFT, null, 6);
            when(announcements.list(null, null, null, null, null, PAGE))
                    .thenReturn(new PageResult<>(List.of(card), PAGE, 11));

            PageResult<ContentItemBrief> result = port.listAnnouncements(null, PAGE);

            var brief = new ContentItemBrief(ID, null, "公告", null, "DRAFT", true, null, 6);
            assertThat(result).isEqualTo(new PageResult<>(List.of(brief), PAGE, 11));
        }

        @Test
        @DisplayName("娱乐文章按城市查询，保留发布状态和精选标志")
        void listsEntertainments() {
            var card = new AdminEntertainmentCard(ID, "cd", EntertainmentCategory.VPN, "专栏", "摘要", null,
                    true, PublishStatus.PUBLISHED, Instant.EPOCH, 7);
            when(entertainments.list("cd", null, null, null, null, PAGE))
                    .thenReturn(new PageResult<>(List.of(card), PAGE, 11));

            PageResult<ContentItemBrief> result = port.listEntertainments(CITY, PAGE);

            var brief = new ContentItemBrief(ID, "cd", "专栏", null, "PUBLISHED", null, true, 7);
            assertThat(result).isEqualTo(new PageResult<>(List.of(brief), PAGE, 11));
        }
    }

    @Nested
    @DisplayName("按已读版本委派状态变更")
    class Changes {
        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("通知启停透传城市和开关，返回保存后的版本")
        void changesNoticeStatus(boolean enabled) {
            when(noticeEditor.status(ID, "cd", 5, enabled)).thenReturn(SAVED);

            assertThat(port.setNoticeEnabled(ID, "cd", 5, enabled)).isEqualTo(RECEIPT);
        }

        @Test
        @DisplayName("公告发布不指定预约时刻，由编辑服务读取时钟")
        void publishesAnnouncement() {
            when(announcementEditor.publish(ID, "cd", 5, null)).thenReturn(SAVED);

            assertThat(port.publishAnnouncement(ID, "cd", 5)).isEqualTo(RECEIPT);
        }

        @Test
        @DisplayName("公告下架可以只按标识和版本定位")
        void unpublishesAnnouncement() {
            when(announcementEditor.unpublish(ID, null, 5)).thenReturn(SAVED);

            assertThat(port.unpublishAnnouncement(ID, null, 5)).isEqualTo(RECEIPT);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("公告置顶与取消置顶均沿用编辑服务的序号规则")
        void pinsAnnouncement(boolean pinned) {
            when(announcementEditor.repin(ID, "cd", 5, pinned, null)).thenReturn(SAVED);

            assertThat(port.pinAnnouncement(ID, "cd", 5, pinned)).isEqualTo(RECEIPT);
        }

        @Test
        @DisplayName("娱乐文章按当前时间发布")
        void publishesEntertainment() {
            when(entertainmentEditor.publish(ID, "cd", 5, null)).thenReturn(SAVED);

            assertThat(port.publishEntertainment(ID, "cd", 5)).isEqualTo(RECEIPT);
        }

        @Test
        @DisplayName("娱乐文章下架时核对城市和版本")
        void unpublishesEntertainment() {
            when(entertainmentEditor.unpublish(ID, "cd", 5)).thenReturn(SAVED);

            assertThat(port.unpublishEntertainment(ID, "cd", 5)).isEqualTo(RECEIPT);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("娱乐文章精选开关按标识和版本提交")
        void featuresEntertainment(boolean featured) {
            when(entertainmentEditor.feature(ID, 5, featured)).thenReturn(SAVED);

            assertThat(port.featureEntertainment(ID, 5, featured)).isEqualTo(RECEIPT);
        }

        @Test
        @DisplayName("编辑服务的版本冲突原样返回调用方")
        void propagatesConflict() {
            var conflict = new ConflictException("版本过期");
            when(announcementEditor.publish(ID, null, 2, null)).thenThrow(conflict);

            assertThatThrownBy(() -> port.publishAnnouncement(ID, null, 2)).isSameAs(conflict);
        }
    }

    private static void authenticate(ActorRole role) {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(UUID.randomUUID().toString(), null, role.authority()));
    }
}
