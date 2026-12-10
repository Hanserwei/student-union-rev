package com.studentunion.content.application.admin;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.content.application.ContentAudit;
import com.studentunion.content.application.admin.draft.EntertainmentDraft;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.domain.Publication;
import com.studentunion.content.domain.entertainment.EntertainmentPost;
import com.studentunion.content.domain.entertainment.EntertainmentPostRepository;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;

/** 娱乐文章的运营写事务，与内容版本及后台审计记录一并提交。 */
@Service
@Transactional
public class EntertainmentEditor {
    private final EntertainmentPostRepository items;
    private final ContentEditContext context;

    EntertainmentEditor(EntertainmentPostRepository items, ContentEditContext context) {
        this.items = items;
        this.context = context;
    }

    /** 按请求中的城市创建娱乐文章，首次保存由仓储分配初始版本。 */
    public ContentRevision create(EntertainmentDraft draft) {
        AggregateVersions.requireNew(draft.expectedVersion());
        UUID id = UUID.randomUUID();
        CityCode city = Objects.requireNonNull(context.city(draft.cityCode()));
        EntertainmentPost item = new EntertainmentPost(id, city, draft.category(), draft.article(), draft.featured(),
                Publication.draft(), draft.media(), draft.externalLinks());
        return save(id, item, ContentAudit.ENTERTAINMENT_CREATED);
    }

    /** 核对原稿所属范围及编辑版本，再替换内容并回到草稿状态。 */
    public ContentRevision edit(UUID id, EntertainmentDraft draft) {
        EntertainmentPost item = find(id);
        context.editing(item, item.cityCode(), draft.cityCode(), draft.expectedVersion());
        item.revise(draft.category(), draft.article(), draft.featured(), draft.media(), draft.externalLinks());
        return save(id, item, ContentAudit.ENTERTAINMENT_UPDATED);
    }

    /**
     * 调整精选位置并返回新版本，保留原稿内容、发布状态与生效时刻。
     * @throws ConflictException 已读版本过期
     */
    public ContentRevision feature(UUID id, long version, boolean featured) {
        EntertainmentPost item = find(id);
        AggregateVersions.require(item, version);
        item.feature(featured);
        return save(id, item, featured ? ContentAudit.ENTERTAINMENT_FEATURED : ContentAudit.ENTERTAINMENT_UNFEATURED);
    }

    /** 开放当前修订稿，保留发布者和生效版本的审计记录。 */
    public ContentRevision publish(UUID id, @Nullable String cityCode, long version, @Nullable Instant publishedAt) {
        EntertainmentPost item = find(id);
        context.changing(item, item.cityCode(), cityCode, version);
        item.publish(publishedAt == null ? context.now() : publishedAt);
        return save(id, item, ContentAudit.ENTERTAINMENT_PUBLISHED);
    }

    /** 下架后公众无法读取该条目，编辑可继续查阅旧稿。 */
    public ContentRevision unpublish(UUID id, @Nullable String cityCode, long version) {
        EntertainmentPost item = find(id);
        context.changing(item, item.cityCode(), cityCode, version);
        item.withdraw();
        return save(id, item, ContentAudit.ENTERTAINMENT_UNPUBLISHED);
    }

    /**
     * 删除运营人员已确认的娱乐文章版本，并在同一事务保留标题、城市及删除原因。
     * @throws ConflictException 稿件状态或版本不允许删除
     * @throws ResourceNotFoundException 娱乐文章不存在
     */
    public void delete(UUID id, long version, String reason) {
        EntertainmentPost item = find(id);
        AggregateVersions.require(item, version);
        item.requireDeletable();
        items.delete(item);
        context.recordDeletion(id, item.cityCode(), ContentAudit.ENTERTAINMENT_DELETED, item.title(), version, reason);
    }

    private EntertainmentPost find(UUID id) {
        return items.findById(id).orElseThrow(() -> new ResourceNotFoundException("娱乐文章不存在"));
    }

    private ContentRevision save(UUID id, EntertainmentPost item, AuditAction action) {
        return context.recorded(id, item.cityCode(), action, items.save(item));
    }
}
