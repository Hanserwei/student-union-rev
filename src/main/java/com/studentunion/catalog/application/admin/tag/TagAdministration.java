package com.studentunion.catalog.application.admin.tag;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.domain.tag.Tag;
import com.studentunion.catalog.domain.tag.TagGroup;
import com.studentunion.catalog.domain.tag.TagGroupRepository;
import com.studentunion.catalog.domain.tag.TagRepository;
import com.studentunion.catalog.infrastructure.admin.tag.AdminTagReader;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.jdbc.AuditedAggregate;
import com.studentunion.shared.jdbc.ForeignKeyConflict;

/** 运营标签与分组分别保存、分别校验版本，每次变更与操作者一同落库。 */
@Service
@Transactional
public class TagAdministration {
    private final TagGroupRepository groups;
    private final TagRepository tags;
    private final AdminAuditRecorder audit;
    private final AdminTagReader reader;

    TagAdministration(TagGroupRepository groups, TagRepository tags, AdminAuditRecorder audit, AdminTagReader reader) {
        this.groups = groups;
        this.tags = tags;
        this.audit = audit;
        this.reader = reader;
    }

    /** 创建可启用或停用的分组，重复编码返回冲突。 */
    public TagWriteResult createGroup(TagGroupFields fields, CurrentUser actor) {
        AggregateVersions.requireNew(fields.expectedVersion());
        UUID id = UUID.randomUUID();
        TagGroup group = new TagGroup(id, fields.code(), fields.name(), fields.multiSelect(), fields.sortOrder(), fields.enabled());
        return record(actor, "TAG_GROUP_CREATED", "TAG_GROUP", id, groups.save(group));
    }

    /** 基于编辑时的版本修改分组，所属标签随分组启用状态决定公开可见性。 */
    public TagWriteResult reviseGroup(UUID id, TagGroupFields fields, long version, CurrentUser actor) {
        TagGroup group = groups.findById(id).orElseThrow(() -> new ResourceNotFoundException("标签分组不存在"));
        AggregateVersions.require(group, version);
        group.recode(fields.code());
        group.configure(fields.name(), fields.multiSelect(), fields.sortOrder(), fields.enabled());
        return record(actor, "TAG_GROUP_UPDATED", "TAG_GROUP", id, groups.save(group));
    }

    /** 创建经成年语义校验的标签，所属分组必须存在。 */
    public TagWriteResult createTag(TagFields fields, CurrentUser actor) {
        AggregateVersions.requireNew(fields.expectedVersion());
        UUID id = UUID.randomUUID();
        Tag tag = new Tag(id, groupReference(fields.groupId()), fields.code(), fields.name(), fields.description(),
                fields.supportNote(), fields.quickFilter(), fields.sortOrder(), fields.enabled());
        return record(actor, "TAG_CREATED", "TAG", id, tags.save(tag));
    }

    /** 整体修订字典项，明确复核新的编码、分组及说明。 */
    public TagWriteResult reviseTag(UUID id, TagFields fields, long version, CurrentUser actor) {
        Tag tag = tags.findById(id).orElseThrow(() -> new ResourceNotFoundException("标签不存在"));
        AggregateVersions.require(tag, version);
        tag.classify(groupReference(fields.groupId()), fields.code());
        tag.describe(fields.name(), fields.description(), fields.supportNote());
        tag.configure(fields.quickFilter(), fields.sortOrder(), fields.enabled());
        return record(actor, "TAG_UPDATED", "TAG", id, tags.save(tag));
    }

    /** 组内有任意标签时返回冲突，避免连带删除筛选字典。 */
    public void deleteGroup(UUID id, long version, String reason, CurrentUser actor) {
        TagGroup group = groups.findForDeletionById(id).orElseThrow(() -> new ResourceNotFoundException("标签分组不存在"));
        AggregateVersions.require(group, version);
        if (tags.hasTagsInGroup(id)) {
            throw new ConflictException("请先删除组内标签");
        }
        ForeignKeyConflict.run(() -> groups.delete(group), "请先删除组内标签");
        audit.record(actor, "catalog", "TAG_GROUP_DELETED", "TAG_GROUP", id.toString(), null, reason,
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
        audit.record(actor, "catalog", "TAG_DELETED", "TAG", id.toString(), null, reason,
                Map.of("version", version, "code", tag.code()));
    }

    private AggregateReference<TagGroup, UUID> groupReference(UUID id) {
        if (!groups.existsById(id)) {
            throw new ResourceNotFoundException("标签分组不存在");
        }
        return AggregateReference.to(id);
    }

    private TagWriteResult record(CurrentUser actor, String action, String type, UUID id, AuditedAggregate saved) {
        long version = Objects.requireNonNull(saved.version());
        audit.record(actor, "catalog", action, type, id.toString(), null, null, Map.of("version", version));
        return new TagWriteResult(id, version);
    }
}
