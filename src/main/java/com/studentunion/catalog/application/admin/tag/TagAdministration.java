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
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 运营标签与分组分别保存、分别校验版本，每次变更与操作者一同落库。 */
@Service
@Transactional
public class TagAdministration {
    private final TagGroupRepository groups;
    private final TagRepository tags;
    private final AdminAuditRecorder audit;

    TagAdministration(TagGroupRepository groups, TagRepository tags, AdminAuditRecorder audit) {
        this.groups = groups;
        this.tags = tags;
        this.audit = audit;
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
