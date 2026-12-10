package com.studentunion.catalog.application.admin.tag;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.catalog.domain.tag.Tag;
import com.studentunion.catalog.domain.tag.TagGroup;
import com.studentunion.catalog.domain.tag.TagGroupRepository;
import com.studentunion.catalog.domain.tag.TagRepository;
import com.studentunion.catalog.domain.tag.TagStatusChange;
import com.studentunion.catalog.infrastructure.admin.AdminTagReader;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.jdbc.AuditedAggregate;
import com.studentunion.shared.jdbc.ForeignKeyConflict;
import com.studentunion.shared.order.OrderAllocation;
import com.studentunion.shared.order.OrderBatch;
import com.studentunion.shared.order.OrderItem;

/** 运营标签与分组分别保存、分别校验版本，每次变更与操作者一同落库。 */
@Service
@Transactional
public class TagAdministration {
    private final TagGroupRepository groups;
    private final TagRepository tags;
    private final AdminAuditRecorder audit;
    private final AdminTagReader reader;
    private final OrderAllocation orders;

    TagAdministration(TagGroupRepository groups, TagRepository tags, AdminAuditRecorder audit, AdminTagReader reader,
            OrderAllocation orders) {
        this.groups = groups;
        this.tags = tags;
        this.audit = audit;
        this.reader = reader;
        this.orders = orders;
    }

    /** 创建可启用或停用的分组，重复编码返回冲突。 */
    public TagWriteResult createGroup(TagGroupFields fields, CurrentUser actor) {
        AggregateVersions.requireNew(fields.expectedVersion());
        UUID id = UUID.randomUUID();
        int order = orders.resolve(fields.sortOrder(), "catalog:tag-groups", groups::maxOrder);
        TagGroup group = new TagGroup(id, fields.code(), fields.name(), fields.multiSelect(), order, fields.enabled());
        return record(actor, CatalogAudit.TAG_GROUP_CREATED, id, groups.save(group));
    }

    /** 基于编辑时的版本修改分组，所属标签随分组启用状态决定公开可见性。 */
    public TagWriteResult reviseGroup(UUID id, TagGroupFields fields, long version, CurrentUser actor) {
        TagGroup group = groups.findById(id).orElseThrow(() -> new ResourceNotFoundException("标签分组不存在"));
        AggregateVersions.require(group, version);
        group.recode(fields.code());
        group.configure(fields.name(), fields.multiSelect(), fields.sortOrder(), fields.enabled());
        return record(actor, CatalogAudit.TAG_GROUP_UPDATED, id, groups.save(group));
    }

    /** 创建经成年语义校验的标签，所属分组必须存在。 */
    public TagWriteResult createTag(TagFields fields, CurrentUser actor) {
        AggregateVersions.requireNew(fields.expectedVersion());
        UUID id = UUID.randomUUID();
        AggregateReference<TagGroup, UUID> group = requireGroupReference(fields.groupId());
        int order = orders.resolve(fields.sortOrder(), "catalog:tags:" + fields.groupId(),
                () -> tags.maxOrder(fields.groupId()));
        Tag tag = new Tag(id, group, fields.code(), fields.name(), fields.description(),
                fields.supportNote(), fields.quickFilter(), order, fields.enabled());
        return record(actor, CatalogAudit.TAG_CREATED, id, tags.save(tag));
    }

    /** 整体修订字典项，明确复核新的编码、分组及说明。更换分组且省略排序时保留标签原序号。 */
    public TagWriteResult reviseTag(UUID id, TagFields fields, long version, CurrentUser actor) {
        Tag tag = tags.findById(id).orElseThrow(() -> new ResourceNotFoundException("标签不存在"));
        AggregateVersions.require(tag, version);
        tag.classify(requireGroupReference(fields.groupId()), fields.code());
        tag.describe(fields.name(), fields.description(), fields.supportNote());
        tag.configure(fields.quickFilter(), fields.sortOrder(), fields.enabled());
        return record(actor, CatalogAudit.TAG_UPDATED, id, tags.save(tag));
    }

    /**
     * 对已读版本修改指定标志，审计仅记录本次明确提交的状态和保存后的版本。
     * @return 标签标识及两个状态标志共用的新版本
     * @throws ResourceNotFoundException 目标标签不存在
     * @throws ConflictException 已读版本过期
     */
    public TagWriteResult changeStatus(UUID id, long version, TagStatusChange change, CurrentUser actor) {
        Tag tag = tags.findById(id).orElseThrow(() -> new ResourceNotFoundException("标签不存在"));
        AggregateVersions.require(tag, version);
        tag.changeStatus(change);
        long saved = Objects.requireNonNull(tags.save(tag).version());

        var detail = new HashMap<String, Object>();
        detail.put("version", saved);
        if (change.enabled() != null)
            detail.put("enabled", change.enabled());
        if (change.quickFilter() != null)
            detail.put("quickFilter", change.quickFilter());
        audit.record(actor, CatalogAudit.TAG_STATUS_CHANGED, id.toString(), null, null, detail);
        return new TagWriteResult(id, saved);
    }

    /** 调整全站标签分组的展示位置，返回附有最新版本和标签的分组目录。 */
    public List<TagGroupAdminView> reorderGroups(List<OrderItem> items, CurrentUser actor) {
        OrderBatch.apply(items, id -> groups.findById(id).orElseThrow(() -> new ResourceNotFoundException("标签分组不存在")),
                TagGroup::reorder, groups::save);
        audit.record(actor, CatalogAudit.TAG_GROUPS_REORDERED, "global", null, null,
                OrderBatch.auditDetails(items));
        return reader.groups();
    }

    /** 校验父分组和各标签归属，在同一事务内保存各自版本并返回组内有序列表。 */
    public List<TagAdminView> reorderTags(UUID groupId, List<OrderItem> items, CurrentUser actor) {
        requireGroupReference(groupId);
        OrderBatch.apply(items, id -> tags.findById(id).filter(tag -> tag.belongsTo(groupId))
                .orElseThrow(() -> new ResourceNotFoundException("分组中没有该标签")),
                Tag::reorder, tags::save);
        audit.record(actor, CatalogAudit.TAGS_REORDERED, groupId.toString(), null, null,
                OrderBatch.auditDetails(items));
        return reader.tags(groupId);
    }

    /** 组内有任意标签时返回冲突，避免连带删除筛选字典。 */
    public void deleteGroup(UUID id, long version, String reason, CurrentUser actor) {
        TagGroup group = groups.findForDeletionById(id).orElseThrow(() -> new ResourceNotFoundException("标签分组不存在"));
        AggregateVersions.require(group, version);
        if (tags.hasTagsInGroup(id)) {
            throw new ConflictException("请先删除组内标签");
        }
        ForeignKeyConflict.run(() -> groups.delete(group), "请先删除组内标签");
        audit.record(actor, CatalogAudit.TAG_GROUP_DELETED, id.toString(), null, reason,
                Map.of("version", version, "code", group.code()));
    }

    /** 仅清理未被档案或专区使用的标签，冲突时给出本次检查观测到的计数。 */
    public void deleteTag(UUID id, long version, String reason, CurrentUser actor) {
        Tag tag = tags.findForDeletionById(id).orElseThrow(() -> new ResourceNotFoundException("标签不存在"));
        AggregateVersions.require(tag, version);
        TagReferences uses = reader.references(id);
        if (uses.listingCount() > 0 || uses.collectionCount() > 0) {
            throw new ConflictException("标签仍被 %d 个档案、%d 个专区引用，无法删除"
                    .formatted(uses.listingCount(), uses.collectionCount()));
        }
        ForeignKeyConflict.run(() -> tags.delete(tag), "标签仍被档案或专区引用，无法删除");
        audit.record(actor, CatalogAudit.TAG_DELETED, id.toString(), null, reason,
                Map.of("version", version, "code", tag.code()));
    }

    private AggregateReference<TagGroup, UUID> requireGroupReference(UUID id) {
        if (!groups.existsById(id)) {
            throw new ResourceNotFoundException("标签分组不存在");
        }
        return AggregateReference.to(id);
    }

    private TagWriteResult record(CurrentUser actor, AuditAction action, UUID id, AuditedAggregate saved) {
        long version = Objects.requireNonNull(saved.version());
        audit.record(actor, action, id.toString(), null, null, Map.of("version", version));
        return new TagWriteResult(id, version);
    }
}
