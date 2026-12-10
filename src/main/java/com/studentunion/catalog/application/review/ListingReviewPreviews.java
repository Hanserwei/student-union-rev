package com.studentunion.catalog.application.review;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.catalog.application.admin.listing.ListingWorkspace;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaFile;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.ReviewCityAuthorizer;

/** 审核员查阅尚未发布的实拍时，逐次校验城市和档案归属，并记录交付前的授权决定。 */
@Service
public class ListingReviewPreviews {
    private final ReviewCityAuthorizer authorization;
    private final ListingWorkspace workspace;
    private final MemberMediaStorage files;
    private final AdminAuditRecorder audit;

    ListingReviewPreviews(ReviewCityAuthorizer authorization, ListingWorkspace workspace, MemberMediaStorage files,
            AdminAuditRecorder audit) {
        this.authorization = authorization;
        this.workspace = workspace;
        this.files = files;
        this.audit = audit;
    }

    /**
     * 文件分片沿用完整预览的鉴权与审计。仅操作访问流水，403 和 404 同样提交，以便追踪失败尝试。
     * @throws ForbiddenException 主体未获本城审核权限
     * @throws ResourceNotFoundException 档案、实拍或指定变体不属于可见范围
     */
    @Transactional(isolation = Isolation.REPEATABLE_READ, noRollbackFor = {ForbiddenException.class,
            ResourceNotFoundException.class})
    public MemberMediaFile read(CurrentUser actor, CityCode city, UUID listingId, UUID mediaId, boolean thumbnail) {
        MemberMediaFile file;
        try {
            authorization.requireReview(actor, city);
            Listing listing = workspace.require(listingId, city);
            ListingMedia media = listing.media().stream()
                    .filter(item -> item.id().equals(mediaId) && item.accessLevel() == AccessLevel.MEMBER_ONLY)
                    .filter(item -> !thumbnail || item.privateThumbnail())
                    .findFirst().orElseThrow(() -> new ResourceNotFoundException("档案实拍不存在"));
            file = files.read(mediaId, thumbnail, media.mediaType().name());
        } catch (ForbiddenException | ResourceNotFoundException denied) {
            audit.record(actor, CatalogAudit.LISTING_REAL_SHOT_PREVIEW_DENIED, listingId.toString(),
                    city, null, Map.of("mediaId", mediaId));
            throw denied;
        }
        audit.record(actor, CatalogAudit.LISTING_REAL_SHOT_PREVIEWED, listingId.toString(),
                city, null, Map.of("mediaId", mediaId));
        return file;
    }
}
