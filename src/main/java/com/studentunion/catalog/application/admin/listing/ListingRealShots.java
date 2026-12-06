package com.studentunion.catalog.application.admin.listing;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.application.admin.listing.view.RealShotCreated;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.MediaType;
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
    public RealShotCreated attach(UUID id, long version, MediaType type, @Nullable Integer sortOrder,
            InputStream original, @Nullable InputStream thumbnail, @Nullable CityCode city, CurrentUser actor) {
        Listing listing = workspace.edit(id, city, version);
        UUID mediaId = UUID.randomUUID();
        int order = sortOrder != null ? sortOrder : OrderAllocation.after(listing.media().stream()
                .filter(media -> media.accessLevel() == AccessLevel.MEMBER_ONLY)
                .mapToInt(ListingMedia::sortOrder).max().orElse(-1));
        listing.addMemberMedia(new ListingMedia(mediaId, AccessLevel.MEMBER_ONLY, type, null, null,
                order, thumbnail != null));
        storage.write(mediaId, type.name(), original, thumbnail);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    storage.deleteQuietly(mediaId);
                }
            }
        });
        ListingChangeResult saved = workspace.save(listing, actor, "LISTING_REAL_SHOT_ADDED", null, Map.of("mediaId", mediaId));
        return new RealShotCreated(mediaId, saved.version());
    }

    /** 提交前原件依然属于旧版本；只有成功提交解除关联才允许清理。 */
    public ListingChangeResult remove(UUID id, long version, UUID mediaId, @Nullable CityCode city, CurrentUser actor) {
        Listing listing = workspace.edit(id, city, version);
        listing.removeMemberMedia(mediaId);
        ListingChangeResult result = workspace.save(listing, actor, "LISTING_REAL_SHOT_REMOVED", null, Map.of("mediaId", mediaId));
        storage.deleteAfterCommit(List.of(mediaId));
        return result;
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
        return workspace.save(listing, actor, "LISTING_REAL_SHOTS_REORDERED", null,
                Map.of("reorderedCount", orderedMediaIds.size(), "orderedMediaIds", orderedMediaIds));
    }
}
