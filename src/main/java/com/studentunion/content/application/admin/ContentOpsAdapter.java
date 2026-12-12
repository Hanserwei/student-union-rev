package com.studentunion.content.application.admin;

import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;

import com.studentunion.content.api.ContentChangeSnapshot;
import com.studentunion.content.api.ContentItemBrief;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.content.api.ContentStatsSnapshot;
import com.studentunion.content.application.admin.view.AdminAnnouncementCard;
import com.studentunion.content.application.admin.view.AdminContentStats;
import com.studentunion.content.application.admin.view.AdminEntertainmentCard;
import com.studentunion.content.application.admin.view.AdminNotice;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

/** 跨模块调用不经过管理端 HTTP 路由，在端口复核管理员角色。读写事务及审计由原用例负责。 */
@PreAuthorize("hasRole(T(com.studentunion.shared.domain.ActorRole).ADMIN.roleName())")
public class ContentOpsAdapter implements ContentOpsPort {
    private final Function<@Nullable CityCode, AdminContentStats> stats;
    private final BiFunction<@Nullable String, PageQuery, PageResult<AdminNotice>> notices;
    private final BiFunction<@Nullable String, PageQuery, PageResult<AdminAnnouncementCard>> announcements;
    private final BiFunction<@Nullable String, PageQuery, PageResult<AdminEntertainmentCard>> entertainments;
    private final NoticeEditor noticeEditor;
    private final AnnouncementEditor announcementEditor;
    private final EntertainmentEditor entertainmentEditor;

    /** 查询函数只接收端口允许的城市和分页条件，编辑服务保留完整的归属、版本及审计校验。 */
    public ContentOpsAdapter(
            Function<@Nullable CityCode, AdminContentStats> stats,
            BiFunction<@Nullable String, PageQuery, PageResult<AdminNotice>> notices,
            BiFunction<@Nullable String, PageQuery, PageResult<AdminAnnouncementCard>> announcements,
            BiFunction<@Nullable String, PageQuery, PageResult<AdminEntertainmentCard>> entertainments,
            NoticeEditor noticeEditor, AnnouncementEditor announcementEditor, EntertainmentEditor entertainmentEditor) {
        this.stats = stats;
        this.notices = notices;
        this.announcements = announcements;
        this.entertainments = entertainments;
        this.noticeEditor = noticeEditor;
        this.announcementEditor = announcementEditor;
        this.entertainmentEditor = entertainmentEditor;
    }

    @Override
    public ContentStatsSnapshot stats(@Nullable CityCode city) {
        AdminContentStats snapshot = stats.apply(city);
        return new ContentStatsSnapshot(snapshot.activeNotices(), snapshot.publishedAnnouncements(),
                snapshot.draftAnnouncements(), snapshot.publishedFaqs(), snapshot.publishedEntertainments());
    }

    @Override
    public PageResult<ContentItemBrief> listNotices(@Nullable CityCode city, PageQuery page) {
        return briefs(notices.apply(code(city), page),
                notice -> new ContentItemBrief(notice.id(), notice.cityCode(), notice.title(),
                        notice.enabled(), null, null, null, notice.version()));
    }

    @Override
    public ContentChangeSnapshot setNoticeEnabled(UUID id, @Nullable String cityCode, long expectedVersion,
            boolean enabled) {
        return change(noticeEditor.status(id, cityCode, expectedVersion, enabled));
    }

    @Override
    public PageResult<ContentItemBrief> listAnnouncements(@Nullable CityCode city, PageQuery page) {
        return briefs(announcements.apply(code(city), page),
                item -> new ContentItemBrief(item.id(), item.cityCode(), item.title(),
                        null, item.publishStatus().name(), item.pinned(), null, item.version()));
    }

    @Override
    public ContentChangeSnapshot publishAnnouncement(UUID id, @Nullable String cityCode, long expectedVersion) {
        return change(announcementEditor.publish(id, cityCode, expectedVersion, null));
    }

    @Override
    public ContentChangeSnapshot unpublishAnnouncement(UUID id, @Nullable String cityCode, long expectedVersion) {
        return change(announcementEditor.unpublish(id, cityCode, expectedVersion));
    }

    @Override
    public ContentChangeSnapshot pinAnnouncement(UUID id, @Nullable String cityCode, long expectedVersion,
            boolean pinned) {
        return change(announcementEditor.repin(id, cityCode, expectedVersion, pinned, null));
    }

    @Override
    public PageResult<ContentItemBrief> listEntertainments(@Nullable CityCode city, PageQuery page) {
        return briefs(entertainments.apply(code(city), page),
                item -> new ContentItemBrief(item.id(), item.cityCode(), item.title(),
                        null, item.publishStatus().name(), null, item.featured(), item.version()));
    }

    @Override
    public ContentChangeSnapshot publishEntertainment(UUID id, @Nullable String cityCode, long expectedVersion) {
        return change(entertainmentEditor.publish(id, cityCode, expectedVersion, null));
    }

    @Override
    public ContentChangeSnapshot unpublishEntertainment(UUID id, @Nullable String cityCode, long expectedVersion) {
        return change(entertainmentEditor.unpublish(id, cityCode, expectedVersion));
    }

    @Override
    public ContentChangeSnapshot featureEntertainment(UUID id, long expectedVersion, boolean featured) {
        return change(entertainmentEditor.feature(id, expectedVersion, featured));
    }

    private static @Nullable String code(@Nullable CityCode city) {
        return city == null ? null : city.value();
    }

    private static <T> PageResult<ContentItemBrief> briefs(PageResult<T> source, Function<T, ContentItemBrief> mapper) {
        return new PageResult<>(source.items().stream().map(mapper).toList(), source.query(), source.totalElements());
    }

    private static ContentChangeSnapshot change(ContentRevision saved) {
        return new ContentChangeSnapshot(saved.id(), saved.version());
    }
}
