package com.studentunion.catalog.application.admin.listing;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.application.admin.listing.view.RealShotCreated;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.order.OrderAllocation;

/** 数据库与私有文件跨资源维护：新文件在回滚后清理，删除的旧文件必须等到数据库提交。 */
@Service
@Transactional
public class ListingRealShots {
    private final ListingWorkspace workspace;
    private final MemberMediaStorage storage;

    ListingRealShots(ListingWorkspace workspace, MemberMediaStorage storage) {
        this.workspace = workspace;
        this.storage = storage;
    }

    /** 服务器分配全新 UUID；乐观锁竞争失败只清理本次上传，不影响已提交的原件。 */
    public RealShotCreated attach(UUID id, long version, RealShotUpload upload,
            @Nullable CityCode city, CurrentUser actor) {
        Listing listing = workspace.edit(id, city, version);
        ComplianceStatus previousStatus = listing.complianceStatus();
        UUID mediaId = UUID.randomUUID();
        int order = upload.sortOrder() != null
                ? upload.sortOrder()
                : OrderAllocation.after(listing.media().stream()
                        .filter(media -> media.accessLevel() == AccessLevel.MEMBER_ONLY)
                        .mapToInt(ListingMedia::sortOrder).max().orElse(-1));
        listing.addMemberMedia(new ListingMedia(mediaId, AccessLevel.MEMBER_ONLY, upload.type(), null, null,
                order, upload.thumbnail() != null));
        storage.write(mediaId, upload.type().name(), upload.original(), upload.thumbnail());
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    storage.deleteQuietly(mediaId);
                }
            }
        });
        ListingChangeResult saved = workspace.saveRevision(listing, previousStatus, actor,
                CatalogAudit.LISTING_REAL_SHOT_ADDED, Map.of("mediaId", mediaId));
        return new RealShotCreated(mediaId, saved.version());
    }

    /** 提交前原件依然属于旧版本；只有成功提交解除关联才允许清理。 */
    public ListingChangeResult remove(UUID id, long version, UUID mediaId, @Nullable CityCode city, CurrentUser actor) {
        Listing listing = workspace.edit(id, city, version);
        ComplianceStatus previousStatus = listing.complianceStatus();
        listing.removeMemberMedia(mediaId);
        ListingChangeResult result = workspace.saveRevision(listing, previousStatus, actor,
                CatalogAudit.LISTING_REAL_SHOT_REMOVED, Map.of("mediaId", mediaId));
        storage.deleteAfterCommit(List.of(mediaId));
        return result;
    }

    /**
     * 按同一档案快照核对版本与全部实拍归属。仅在这次聚合写入和审计共同提交后释放文件。
     * @return 移除全部所选实拍后的档案版本和核验、发布状态
     * @throws com.studentunion.shared.error.BusinessException 标识重复或数量不在允许范围内
     * @throws ConflictException 档案版本已过期
     * @throws com.studentunion.shared.error.ResourceNotFoundException 档案或其中一项实拍不在指定范围内
     */
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public ListingChangeResult removeBatch(UUID id, long version, List<UUID> mediaIds,
            @Nullable CityCode city, CurrentUser actor) {
        Listing listing = workspace.edit(id, city, version);
        ComplianceStatus previousStatus = listing.complianceStatus();
        listing.removeMemberMedia(mediaIds);
        ListingChangeResult saved = workspace.saveRevision(listing, previousStatus, actor,
                CatalogAudit.LISTING_REAL_SHOTS_REMOVED, Map.of("removedMediaIds", mediaIds));
        storage.deleteAfterCommit(mediaIds);
        return saved;
    }

    /**
     * 在同一数据库快照读取档案版本及其全部实拍，避免并发上传被误判为本次遗漏的标识。
     * @throws ConflictException 客户端档案版本已过期
     */
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public ListingChangeResult reorder(UUID id, long version, List<UUID> orderedMediaIds,
            @Nullable CityCode city, CurrentUser actor) {
        Listing listing = workspace.edit(id, city, version);
        listing.reorderMemberMedia(orderedMediaIds);
        return workspace.save(listing, actor, CatalogAudit.LISTING_REAL_SHOTS_REORDERED, null,
                Map.of("reorderedCount", orderedMediaIds.size(), "orderedMediaIds", orderedMediaIds));
    }
}
