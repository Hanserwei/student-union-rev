package com.studentunion.catalog.application.review;

import java.time.Clock;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.application.admin.listing.ListingWorkspace;
import com.studentunion.catalog.application.admin.listing.view.AdminListingDetail;
import com.studentunion.catalog.application.admin.listing.view.AdminListingFilter;
import com.studentunion.catalog.application.admin.listing.view.AdminListingRow;
import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.application.admin.listing.view.ListingReviewStats;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.domain.listing.ReviewFindings;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.infrastructure.admin.listing.AdminListingReader;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaFile;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.ReviewCityAuthorizer;

/** 审核授权先于任何队列、对象或文件查询；具体资源必须归属已授权城市。 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ListingReviews {
    private final ReviewCityAuthorizer authorization;
    private final AdminListingReader reader;
    private final ListingWorkspace workspace;
    private final MemberMediaStorage files;
    private final Clock clock;

    ListingReviews(ReviewCityAuthorizer authorization, AdminListingReader reader, ListingWorkspace workspace,
            MemberMediaStorage files, Clock clock) {
        this.authorization = authorization;
        this.reader = reader;
        this.workspace = workspace;
        this.files = files;
        this.clock = clock;
    }

    /** 城市队列包含当前筛选的核验结论，可以按发布状态和编号、花名、地标收窄。 */
    public PageResult<AdminListingRow> queue(CurrentUser actor, CityCode city, ComplianceStatus compliance,
            @Nullable PublishStatus publication, @Nullable String query, PageQuery page) {
        authorization.requireReview(actor, city);
        return reader.search(new AdminListingFilter(city, null, publication, compliance, null, query), page);
    }

    /** 仅统计本次审核会话已授权的站点。 */
    public ListingReviewStats stats(CurrentUser actor, CityCode city) {
        authorization.requireReview(actor, city);
        return reader.stats(city);
    }

    /** 读取提交审核的完整资料，其他城市的标识与不存在统一返回 404。 */
    public AdminListingDetail detail(CurrentUser actor, CityCode city, UUID id) {
        authorization.requireReview(actor, city);
        return AdminListingDetail.from(workspace.require(id, city));
    }

    /** 可读未发布资料的会员实拍；媒体归属、级别及缩略图存在性均由服务端核对。 */
    public MemberMediaFile preview(CurrentUser actor, CityCode city, UUID id, UUID mediaId, boolean thumbnail) {
        authorization.requireReview(actor, city);
        Listing listing = workspace.require(id, city);
        ListingMedia media = listing.media().stream()
                .filter(item -> item.id().equals(mediaId) && item.accessLevel() == AccessLevel.MEMBER_ONLY)
                .filter(item -> !thumbnail || item.privateThumbnail() || item.thumbnailUrl() != null)
                .findFirst().orElseThrow(() -> new ResourceNotFoundException("档案实拍不存在"));
        return files.read(mediaId, thumbnail, media.mediaType().name());
    }

    /** 由当前主体对提交版本签署三项人工结论，操作审计与合规状态同时生效。 */
    @Transactional
    public ListingChangeResult verify(CurrentUser actor, CityCode city, UUID id, long version, ReviewFindings findings,
            @Nullable String note) {
        authorization.requireReview(actor, city);
        Listing listing = workspace.edit(id, city, version);
        listing.verifyCompliance(actor, findings, clock.instant());
        return workspace.save(listing, actor, "LISTING_COMPLIANCE_VERIFIED", note);
    }

    /** 同一写入撤销核验并停止公开，记录原因为事后复核保留依据。 */
    @Transactional
    public ListingChangeResult revoke(CurrentUser actor, CityCode city, UUID id, long version, String reason) {
        authorization.requireReview(actor, city);
        Listing listing = workspace.edit(id, city, version);
        listing.revokeCompliance();
        return workspace.save(listing, actor, "LISTING_COMPLIANCE_REVOKED", reason);
    }
}
