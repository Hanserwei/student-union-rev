package com.studentunion.content.application.admin;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.content.application.ContentAudit;
import com.studentunion.content.application.admin.draft.FaqDraft;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.domain.PublishStatus;
import com.studentunion.content.domain.faq.FaqItem;
import com.studentunion.content.domain.faq.FaqItemRepository;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.order.OrderBatch;
import com.studentunion.shared.order.OrderItem;

/** 问答的运营写事务，与内容版本及后台审计记录一并提交。 */
@Service
@Transactional
public class FaqEditor {
    private final FaqItemRepository items;
    private final ContentEditContext context;

    FaqEditor(FaqItemRepository items, ContentEditContext context) {
        this.items = items;
        this.context = context;
    }

    /** 按请求中的城市创建问答，首次保存由仓储分配初始版本。 */
    public ContentRevision create(FaqDraft draft) {
        AggregateVersions.requireNew(draft.expectedVersion());
        UUID id = UUID.randomUUID();
        CityCode city = context.city(draft.cityCode());
        int order = context.position(draft.sortOrder(), "FAQ", city, () -> items.maxOrder(city));
        FaqItem item = new FaqItem(id, city, draft.question(), draft.answer(), order,
                PublishStatus.DRAFT, context.now(), draft.category(), draft.keywords().toArray(String[]::new));
        return save(id, item, ContentAudit.FAQ_CREATED);
    }

    /** 核对原稿所属范围及编辑版本，再替换内容并回到草稿状态。 */
    public ContentRevision edit(UUID id, FaqDraft draft) {
        FaqItem item = find(id);
        context.editing(item, item.cityCode(), draft.cityCode(), draft.expectedVersion());
        item.revise(draft.question(), draft.answer(), draft.category(), draft.keywords().toArray(String[]::new),
                draft.sortOrder(), context.now());
        return save(id, item, ContentAudit.FAQ_UPDATED);
    }

    /** 开放当前修订稿，保留发布者和生效版本的审计记录。 */
    public ContentRevision publish(UUID id, @Nullable String cityCode, long version) {
        FaqItem item = find(id);
        context.changing(item, item.cityCode(), cityCode, version);
        item.publish();
        return save(id, item, ContentAudit.FAQ_PUBLISHED);
    }

    /** 下架后公众无法读取该条目，编辑可继续查阅旧稿。 */
    public ContentRevision unpublish(UUID id, @Nullable String cityCode, long version) {
        FaqItem item = find(id);
        context.changing(item, item.cityCode(), cityCode, version);
        item.withdraw();
        return save(id, item, ContentAudit.FAQ_UNPUBLISHED);
    }

    /**
     * 删除运营人员已确认的问答版本，并在同一事务保留标题、城市及删除原因。
     * @throws ConflictException 稿件状态或版本不允许删除
     * @throws ResourceNotFoundException 问答不存在
     */
    public void delete(UUID id, long version, String reason) {
        FaqItem item = find(id);
        AggregateVersions.require(item, version);
        item.requireDeletable();
        items.delete(item);
        context.recordDeletion(id, item.cityCode(), ContentAudit.FAQ_DELETED, item.title(), version, reason);
    }

    /** 在显式全站或单城范围内重排，成功时返回与输入逐项对应的新版本。 */
    public List<ContentRevision> reorder(@Nullable String cityCode, List<OrderItem> changes) {
        CityCode city = context.city(cityCode);
        Map<UUID, Long> versions = OrderBatch.apply(changes,
                id -> items.findById(id).filter(item -> Objects.equals(item.cityCode(), city))
                        .orElseThrow(() -> new ResourceNotFoundException("指定范围没有该稿件")),
                FaqItem::reorder, items::save);
        return context.reordered(ContentAudit.FAQS_REORDERED, city, changes, versions);
    }

    private FaqItem find(UUID id) {
        return items.findById(id).orElseThrow(() -> new ResourceNotFoundException("问答不存在"));
    }

    private ContentRevision save(UUID id, FaqItem item, AuditAction action) {
        return context.recorded(id, item.cityCode(), action, items.save(item));
    }
}
