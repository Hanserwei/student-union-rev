package com.studentunion.catalog.application.admin.listing.ops;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.api.CatalogAdminStatsSnapshot;
import com.studentunion.catalog.api.CatalogCollectionBrief;
import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.catalog.api.CatalogListingChange;
import com.studentunion.catalog.api.CatalogListingSnapshot;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.catalog.api.CatalogReviewStatsSnapshot;
import com.studentunion.catalog.application.admin.collection.AdminCollectionDetail;
import com.studentunion.catalog.application.admin.collection.AdminCollectionRow;
import com.studentunion.catalog.application.admin.collection.CollectionAdministration;
import com.studentunion.catalog.application.admin.listing.ListingAdministration;
import com.studentunion.catalog.application.admin.listing.view.AdminListingDetail;
import com.studentunion.catalog.application.admin.listing.view.AdminListingFilter;
import com.studentunion.catalog.application.admin.listing.view.AdminListingRow;
import com.studentunion.catalog.application.admin.listing.view.AdminListingStats;
import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.application.admin.listing.view.ListingReviewStats;
import com.studentunion.catalog.application.review.ListingReviews;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.infrastructure.admin.CatalogTargetReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.OperationReason;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.CurrentUserResolver;

/** 跨模块调用不经过管理路由，须在入口校验管理员角色。审核分城、对象归属、版本和审计仍由原用例处理。 */
@Component
class CatalogOpsAdapter implements CatalogOpsPort {
    private final ListingAdministration listings;
    private final ListingReviews reviews;
    private final CollectionAdministration collections;
    private final CatalogTargetReader targets;
    private final CurrentUserResolver actors;

    CatalogOpsAdapter(ListingAdministration listings, ListingReviews reviews, CollectionAdministration collections,
            CatalogTargetReader targets, CurrentUserResolver actors) {
        this.listings = listings;
        this.reviews = reviews;
        this.collections = collections;
        this.targets = targets;
        this.actors = actors;
    }

    @Override
    public CatalogAdminStatsSnapshot adminStats(@Nullable CityCode city) {
        requireAdmin(actors.resolve());
        AdminListingStats stats = listings.stats(city);
        return new CatalogAdminStatsSnapshot(
                stats.totalListings(), stats.publishedListings(), stats.draftListings(), stats.unpublishedListings(),
                stats.pendingComplianceListings(), stats.revokedListings(), stats.openAvailabilityListings(),
                stats.publishedCollections());
    }

    @Override
    public CatalogReviewStatsSnapshot reviewStats(CurrentUser actor, CityCode city) {
        ListingReviewStats stats = reviews.stats(actor, city);
        return new CatalogReviewStatsSnapshot(stats.pendingCount(), stats.verifiedUnpublishedCount(),
                stats.revokedCount());
    }

    @Override
    public PageResult<CatalogListingBrief> searchListings(@Nullable CityCode city, @Nullable String query,
            PageQuery page) {
        requireAdmin(actors.resolve());
        var filter = new AdminListingFilter(city, null, null, null, null, query);
        return listingPage(listings.search(filter, page));
    }

    @Override
    public Optional<CatalogListingBrief> listingByCode(CityCode city, String displayCode) {
        requireAdmin(actors.resolve());
        return targets.listingByCode(city, displayCode);
    }

    @Override
    public Optional<CatalogCollectionBrief> collection(CityCode city, UUID id) {
        requireAdmin(actors.resolve());
        return targets.collection(city, id);
    }

    @Override
    public CatalogListingSnapshot listingDetail(UUID listingId, @Nullable CityCode city) {
        requireAdmin(actors.resolve());
        AdminListingDetail detail = listings.detail(listingId, city);
        return new CatalogListingSnapshot(
                detail.id(), detail.cityCode(), detail.displayCode(), detail.stageName(),
                detail.availabilityStatus(), detail.publishStatus().name(), detail.complianceStatus().name(),
                detail.memberMedia().size(), detail.publishedAt(), detail.version());
    }

    @Override
    public CatalogListingChange changeAvailability(UUID listingId, long expectedVersion, AvailabilityStatus status,
            @Nullable CityCode city, CurrentUser actor) {
        requireAdmin(actor);
        return change(listings.availability(listingId, expectedVersion, status, city, actor));
    }

    @Override
    public CatalogListingChange publishListing(UUID listingId, long expectedVersion, @Nullable CityCode city,
            CurrentUser actor) {
        requireAdmin(actor);
        return change(listings.publish(listingId, expectedVersion, city, actor));
    }

    @Override
    public CatalogListingChange unpublishListing(UUID listingId, long expectedVersion, String reason,
            @Nullable CityCode city, CurrentUser actor) {
        requireAdmin(actor);
        requireReason(reason);
        return change(listings.unpublish(listingId, expectedVersion, reason, city, actor));
    }

    @Override
    public PageResult<CatalogListingBrief> reviewQueue(CurrentUser actor, CityCode city, PageQuery page) {
        return listingPage(reviews.queue(actor, city, ComplianceStatus.PENDING, null, null, page));
    }

    @Override
    public Optional<CatalogListingBrief> pendingListing(CurrentUser actor, CityCode city, UUID id) {
        try {
            AdminListingDetail detail = reviews.detail(actor, city, id);
            if (detail.complianceStatus() != ComplianceStatus.PENDING) {
                return Optional.empty();
            }
            return Optional.of(new CatalogListingBrief(detail.id(), detail.cityCode(), detail.displayCode(),
                    detail.stageName(), detail.availabilityStatus(), detail.publishStatus().name(),
                    detail.complianceStatus().name(), detail.version()));
        } catch (ResourceNotFoundException missing) {
            return Optional.empty();
        }
    }

    @Override
    public CatalogListingChange revokeListingVerification(CurrentUser actor, CityCode city, UUID listingId,
            long expectedVersion, String reason) {
        requireReason(reason);
        return change(reviews.revoke(actor, city, listingId, expectedVersion, reason));
    }

    @Override
    public PageResult<CatalogCollectionBrief> listCollections(@Nullable CityCode city, PageQuery page) {
        requireAdmin(actors.resolve());
        PageResult<AdminCollectionRow> result = collections.list(city, null, page);
        List<CatalogCollectionBrief> items = result.items().stream()
                .map(row -> new CatalogCollectionBrief(row.id(), row.cityCode(), row.slug(), row.title(),
                        row.publishStatus().name(), row.version()))
                .toList();
        return new PageResult<>(items, result.query(), result.totalElements());
    }

    @Override
    public CatalogCollectionBrief setCollectionPublished(UUID id, long expectedVersion, boolean published,
            @Nullable String cityCode, CurrentUser actor) {
        requireAdmin(actor);
        AdminCollectionDetail detail = collections.setPublished(id, expectedVersion, published, cityCode, actor);
        return new CatalogCollectionBrief(detail.id(), detail.cityCode(), detail.slug(), detail.title(),
                detail.publishStatus().name(), detail.version());
    }

    private static PageResult<CatalogListingBrief> listingPage(PageResult<AdminListingRow> result) {
        List<CatalogListingBrief> items = result.items().stream()
                .map(row -> new CatalogListingBrief(
                        row.id(), row.cityCode(), row.displayCode(), row.stageName(),
                        AvailabilityStatus.valueOf(row.availabilityStatus()), row.publishStatus(),
                        row.complianceStatus(), row.version()))
                .toList();
        return new PageResult<>(items, result.query(), result.totalElements());
    }

    private static CatalogListingChange change(ListingChangeResult result) {
        return new CatalogListingChange(result.id(), result.version(), result.publishStatus().name(),
                result.complianceStatus().name());
    }

    private static void requireAdmin(CurrentUser actor) {
        if (!actor.hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("档案及专区运营仅允许管理员操作");
        }
    }

    private static void requireReason(String reason) {
        if (!OperationReason.valid(reason)) {
            throw new BusinessException("下架或撤销核验须填写 1 至 500 字非空白原因");
        }
    }
}
