package com.studentunion.content.application.admin;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.content.AnnouncementPublishedEvent;
import com.studentunion.content.application.ContentAudit;
import com.studentunion.content.application.admin.draft.AnnouncementDraft;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.domain.Publication;
import com.studentunion.content.domain.announcement.Announcement;
import com.studentunion.content.domain.announcement.AnnouncementRepository;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.order.OrderBatch;
import com.studentunion.shared.order.OrderItem;

/** 公告的运营写事务，与内容版本及后台审计记录一并提交。 */
@Service
@Transactional
public class AnnouncementEditor {
    private final AnnouncementRepository items;
    private final ContentEditContext context;
    private final ApplicationEventPublisher events;

    AnnouncementEditor(AnnouncementRepository items, ContentEditContext context, ApplicationEventPublisher events) {
        this.items = items;
        this.context = context;
        this.events = events;
    }

    /** 按请求中的城市创建公告，首次保存由仓储分配初始版本。 */
    public ContentRevision create(AnnouncementDraft draft) {
        AggregateVersions.requireNew(draft.expectedVersion());
        UUID id = UUID.randomUUID();
        CityCode city = context.city(draft.cityCode());
        Announcement item = new Announcement(id, city, draft.category(), draft.article(), draft.thumbnailUrl(),
                draft.sourceName(), draft.sourceAvatarUrl(), draft.topics().toArray(String[]::new),
                draft.referencedListingCodes().toArray(String[]::new), draft.externalLinks(),
                Boolean.TRUE.equals(draft.pinned()),
                Objects.requireNonNullElse(draft.pinOrder(), 0), Publication.draft());
        return save(id, item, ContentAudit.ANNOUNCEMENT_CREATED);
    }

    /** 核对原稿所属范围及编辑版本，再替换内容并回到草稿状态。 */
    public ContentRevision edit(UUID id, AnnouncementDraft draft) {
        Announcement item = find(id);
        context.editing(item, item.cityCode(), draft.cityCode(), draft.expectedVersion());
        item.reviseArticle(draft.article(), draft.topics().toArray(String[]::new),
                draft.referencedListingCodes().toArray(String[]::new), draft.externalLinks());
        item.configureCard(draft.category(), draft.thumbnailUrl(), draft.sourceName(), draft.sourceAvatarUrl(),
                draft.pinned(), draft.pinOrder());
        return save(id, item, ContentAudit.ANNOUNCEMENT_UPDATED);
    }

    /**
     * 发布当前修订稿并返回新版本。预约发布也在本次事务内登记事件，生效时间由稿件的发布计划决定。
     * @throws ResourceNotFoundException 公告不存在或不属于指定城市
     * @throws ConflictException 已读版本过期
     */
    public ContentRevision publish(UUID id, @Nullable String cityCode, long version, @Nullable Instant publishedAt) {
        Announcement item = find(id);
        context.changing(item, item.cityCode(), cityCode, version);
        Instant occurredAt = context.now();
        Instant effectiveAt = publishedAt == null ? occurredAt : publishedAt;
        item.publish(effectiveAt);
        ContentRevision revision = save(id, item, ContentAudit.ANNOUNCEMENT_PUBLISHED);

        // 城市入参仅用于可选的归属校验，省略时仍须按原稿范围通知订阅者。
        events.publishEvent(new AnnouncementPublishedEvent(UUID.randomUUID(), id, item.cityCode(), item.title(),
                effectiveAt, occurredAt));
        return revision;
    }

    /** 下架后公众无法读取该条目，编辑可继续查阅旧稿。 */
    public ContentRevision unpublish(UUID id, @Nullable String cityCode, long version) {
        Announcement item = find(id);
        context.changing(item, item.cityCode(), cityCode, version);
        item.withdraw();
        return save(id, item, ContentAudit.ANNOUNCEMENT_UNPUBLISHED);
    }

    /** 核对所属城市与已读版本后调整展示顺序，置顶审计与版本修改同事务提交。 */
    public ContentRevision repin(UUID id, @Nullable String cityCode, long version, boolean pinned,
            @Nullable Integer pinOrder) {
        Announcement item = find(id);
        context.changing(item, item.cityCode(), cityCode, version);
        int order = pinned
                ? context.position(pinOrder, "ANNOUNCEMENT", item.cityCode(), () -> items.maxOrder(item.cityCode()))
                : Objects.requireNonNullElse(pinOrder, item.pinOrder());
        item.repin(pinned, order);
        return save(id, item, ContentAudit.ANNOUNCEMENT_REPINNED);
    }

    /**
     * 删除运营人员已确认的公告版本，并在同一事务保留标题、城市及删除原因。
     * @throws ConflictException 稿件状态或版本不允许删除
     * @throws ResourceNotFoundException 公告不存在
     */
    public void delete(UUID id, long version, String reason) {
        Announcement item = find(id);
        AggregateVersions.require(item, version);
        item.requireDeletable();
        items.delete(item);
        context.recordDeletion(id, item.cityCode(), ContentAudit.ANNOUNCEMENT_DELETED, item.title(), version, reason);
    }

    /** 在显式全站或单城范围内重排，成功时返回与输入逐项对应的新版本。 */
    public List<ContentRevision> reorderPinned(@Nullable String cityCode, List<OrderItem> changes) {
        CityCode city = context.city(cityCode);
        Map<UUID, Long> versions = OrderBatch.apply(changes,
                id -> items.findById(id).filter(item -> Objects.equals(item.cityCode(), city))
                        .orElseThrow(() -> new ResourceNotFoundException("指定范围没有该稿件")),
                Announcement::reorderPinned, items::save);
        return context.reordered(ContentAudit.ANNOUNCEMENTS_PIN_ORDER_UPDATED, city, changes, versions);
    }

    private Announcement find(UUID id) {
        return items.findById(id).orElseThrow(() -> new ResourceNotFoundException("公告不存在"));
    }

    private ContentRevision save(UUID id, Announcement item, AuditAction action) {
        return context.recorded(id, item.cityCode(), action, items.save(item));
    }
}
