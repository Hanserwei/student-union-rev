package com.studentunion.content.application.admin;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.content.application.ContentAudit;
import com.studentunion.content.application.admin.draft.NoticeDraft;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.domain.notice.SiteNotice;
import com.studentunion.content.domain.notice.SiteNoticeRepository;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.order.OrderBatch;
import com.studentunion.shared.order.OrderItem;

/** 通知条的运营写事务，与内容版本及后台审计记录一并提交。 */
@Service
@Transactional
public class NoticeEditor {
    private final SiteNoticeRepository items;
    private final ContentEditContext context;

    NoticeEditor(SiteNoticeRepository items, ContentEditContext context) {
        this.items = items;
        this.context = context;
    }

    /** 按请求中的城市创建通知条，首次保存由仓储分配初始版本。 */
    public ContentRevision create(NoticeDraft draft) {
        AggregateVersions.requireNew(draft.expectedVersion());
        UUID id = UUID.randomUUID();
        CityCode city = context.city(draft.cityCode());
        int order = context.position(draft.sortOrder(), "NOTICE", city, () -> items.maxOrder(city));
        SiteNotice item = new SiteNotice(id, city, draft.title(), draft.summary(), draft.content(), draft.startsAt(),
                draft.endsAt(), Boolean.TRUE.equals(draft.enabled()), order, draft.links());
        return save(id, item, ContentAudit.NOTICE_CREATED);
    }

    /** 核对原稿所属范围及编辑版本，再替换内容并暂停展示。 */
    public ContentRevision edit(UUID id, NoticeDraft draft) {
        SiteNotice item = find(id);
        context.editing(item, item.cityCode(), draft.cityCode(), draft.expectedVersion());
        item.revise(draft.title(), draft.summary(), draft.content(), draft.links());
        item.reschedule(draft.startsAt(), draft.endsAt(), draft.sortOrder());
        return save(id, item, ContentAudit.NOTICE_UPDATED);
    }

    /** 确认有效窗口后显式启停，修订后的通知须通过本入口重新启用。 */
    public ContentRevision status(UUID id, @Nullable String cityCode, long version, boolean enabled) {
        SiteNotice item = find(id);
        context.changing(item, item.cityCode(), cityCode, version);
        if (enabled) {
            item.enable();
        } else {
            item.disable();
        }
        return save(id, item, ContentAudit.NOTICE_STATUS_CHANGED);
    }

    /**
     * 删除运营人员已确认的通知条版本，并在同一事务保留标题、城市及删除原因。
     * @throws ConflictException 稿件状态或版本不允许删除
     * @throws ResourceNotFoundException 通知条不存在
     */
    public void delete(UUID id, long version, String reason) {
        SiteNotice item = find(id);
        AggregateVersions.require(item, version);
        item.requireDeletable();
        items.delete(item);
        context.recordDeletion(id, item.cityCode(), ContentAudit.NOTICE_DELETED, item.title(), version, reason);
    }

    /** 在显式全站或单城范围内重排，成功时返回与输入逐项对应的新版本。 */
    public List<ContentRevision> reorder(@Nullable String cityCode, List<OrderItem> changes) {
        CityCode city = context.city(cityCode);
        Map<UUID, Long> versions = OrderBatch.apply(changes,
                id -> items.findById(id).filter(item -> Objects.equals(item.cityCode(), city))
                        .orElseThrow(() -> new ResourceNotFoundException("指定范围没有该稿件")),
                SiteNotice::reorder, items::save);
        return context.reordered(ContentAudit.NOTICES_REORDERED, city, changes, versions);
    }

    private SiteNotice find(UUID id) {
        return items.findById(id).orElseThrow(() -> new ResourceNotFoundException("通知条不存在"));
    }

    private ContentRevision save(UUID id, SiteNotice item, AuditAction action) {
        return context.recorded(id, item.cityCode(), action, items.save(item));
    }
}
