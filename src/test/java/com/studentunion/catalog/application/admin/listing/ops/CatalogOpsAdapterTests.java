package com.studentunion.catalog.application.admin.listing.ops;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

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
import com.studentunion.catalog.application.detail.MemberMediaDescriptor;
import com.studentunion.catalog.application.review.ListingReviews;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.collection.RuleMode;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.infrastructure.admin.CatalogTargetReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.security.CurrentUserResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("档案运营端口的授权与委派")
class CatalogOpsAdapterTests {
    private static final CityCode CITY = new CityCode("cd");
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private static final CurrentUser REVIEWER = new CurrentUser(UUID.randomUUID().toString(),
            Set.of(ActorRole.REVIEWER));
    private static final UUID ID = UUID.randomUUID();
    private static final PageQuery PAGE = PageQuery.of(1, 5);
    private static final AdminListingRow ROW = new AdminListingRow(ID, CITY.value(), UUID.randomUUID(), "A1",
            "示例", "中心", "RESTING", "DRAFT", "PENDING", Instant.EPOCH, 7L);

    private final ListingAdministration listings = mock();
    private final ListingReviews reviews = mock();
    private final CollectionAdministration collections = mock();
    private final CurrentUserResolver actors = mock();
    private final CatalogTargetReader targets = mock(CatalogTargetReader.class);
    private final CatalogOpsPort port = new CatalogOpsAdapter(listings, reviews, collections, targets, actors);

    @Test
    @DisplayName("运营端口只允许约定操作，不能签发核验结论或取得实拍")
    void exposesOnlyAllowedOperations() {
        assertThat(CatalogOpsPort.class.getMethods()).extracting(Method::getName)
                .containsExactlyInAnyOrder("adminStats", "reviewStats", "searchListings", "listingDetail",
                        "changeAvailability", "publishListing", "unpublishListing", "reviewQueue", "pendingListing",
                        "revokeListingVerification", "listingByCode", "collection", "listCollections",
                        "setCollectionPublished");
    }

    @Nested
    @DisplayName("档案及专区管理查询")
    class AdminQueries {
        @BeforeEach
        void authenticatedAdmin() {
            when(actors.resolve()).thenReturn(ADMIN);
        }

        @Test
        @DisplayName("审核员无法绕过管理路由检索全站档案")
        void forbidsAdminQueryByReviewer() {
            when(actors.resolve()).thenReturn(REVIEWER);

            assertThatThrownBy(() -> port.listingByCode(CITY, "A01")).isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(() -> port.collection(CITY, UUID.randomUUID())).isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(() -> port.searchListings(null, null, PAGE)).isInstanceOf(ForbiddenException.class);

            verifyNoInteractions(listings);
        }

        @Test
        @DisplayName("管理员可以读取全站统计，各维度计数独立保留")
        void globalStats() {
            when(listings.stats(null)).thenReturn(new AdminListingStats(12, 7, 3, 2, 4, 1, 5, 6));

            assertThat(port.adminStats(null)).isEqualTo(new CatalogAdminStatsSnapshot(12, 7, 3, 2, 4, 1, 5, 6));
        }

        @Test
        @DisplayName("检索只限定显式城市和关键词，保留原页码及全部匹配数")
        void searchesAllStatuses() {
            var filter = new AdminListingFilter(CITY, null, null, null, null, "示例");
            when(listings.search(filter, PAGE)).thenReturn(new PageResult<>(List.of(ROW), PAGE, 6));

            PageResult<CatalogListingBrief> result = port.searchListings(CITY, "示例", PAGE);

            assertThat(result.query()).isEqualTo(PAGE);
            assertThat(result.totalElements()).isEqualTo(6);
            assertThat(result.items()).containsExactly(new CatalogListingBrief(ID, "cd", "A1", "示例",
                    AvailabilityStatus.RESTING, "DRAFT", "PENDING", 7L));
        }

        @Test
        @DisplayName("档案详情按城市定位，会员实拍只返回数量")
        void countsMediaWithoutExposingDescriptors() {
            AdminListingDetail detail = mock();
            when(detail.id()).thenReturn(ID);
            when(detail.cityCode()).thenReturn(CITY.value());
            when(detail.displayCode()).thenReturn("A1");
            when(detail.stageName()).thenReturn("示例");
            when(detail.availabilityStatus()).thenReturn(AvailabilityStatus.RESTING);
            when(detail.publishStatus()).thenReturn(PublishStatus.DRAFT);
            when(detail.complianceStatus()).thenReturn(ComplianceStatus.PENDING);
            when(detail.version()).thenReturn(7L);
            when(detail.memberMedia())
                    .thenReturn(List.of(new MemberMediaDescriptor(UUID.randomUUID(), "IMAGE", true, 0)));
            when(listings.detail(ID, CITY)).thenReturn(detail);

            assertThat(port.listingDetail(ID, CITY)).isEqualTo(new CatalogListingSnapshot(
                    ID, "cd", "A1", "示例", AvailabilityStatus.RESTING, "DRAFT", "PENDING", 1, null, 7L));
        }

        @Test
        @DisplayName("专区列表不限制发布状态且保留分页信息")
        void listsCollections() {
            var row = new AdminCollectionRow(ID, "cd", "daily", "每日", "说明", null,
                    RuleMode.MANUAL, 1, PublishStatus.DRAFT, 4L);
            when(collections.list(null, null, PAGE)).thenReturn(new PageResult<>(List.of(row), PAGE, 6));

            assertThat(port.listCollections(null, PAGE)).isEqualTo(new PageResult<>(
                    List.of(new CatalogCollectionBrief(ID, "cd", "daily", "每日", "DRAFT", 4L)), PAGE, 6));
        }
    }

    @Nested
    @DisplayName("档案及专区状态操作")
    class AdminChanges {
        @Test
        @DisplayName("审核员不能直接发布档案")
        void forbidsPublishByReviewer() {
            assertThatThrownBy(() -> port.publishListing(ID, 7L, CITY, REVIEWER))
                    .isInstanceOf(ForbiddenException.class);

            verifyNoInteractions(listings);
        }

        @Test
        @DisplayName("营业状态、版本和显式城市原样交给档案用例")
        void changesAvailability() {
            when(listings.availability(ID, 7L, AvailabilityStatus.OPEN, CITY, ADMIN))
                    .thenReturn(new ListingChangeResult(ID, 8L, PublishStatus.DRAFT, ComplianceStatus.PENDING));

            assertThat(port.changeAvailability(ID, 7L, AvailabilityStatus.OPEN, CITY, ADMIN))
                    .isEqualTo(new CatalogListingChange(ID, 8L, "DRAFT", "PENDING"));
        }

        @Test
        @DisplayName("原发布用例拒绝未核验档案时向调用方传递冲突")
        void propagatesPublicationConflict() {
            var conflict = new ConflictException("档案尚未核验");
            when(listings.publish(ID, 7L, null, ADMIN)).thenThrow(conflict);

            assertThatThrownBy(() -> port.publishListing(ID, 7L, null, ADMIN)).isSameAs(conflict);
        }

        @Test
        @DisplayName("下架保留原因和核验结论")
        void unpublishesWithoutRevoking() {
            when(listings.unpublish(ID, 7L, "暂时下架", CITY, ADMIN))
                    .thenReturn(new ListingChangeResult(ID, 8L, PublishStatus.UNPUBLISHED, ComplianceStatus.VERIFIED));

            assertThat(port.unpublishListing(ID, 7L, "暂时下架", CITY, ADMIN))
                    .isEqualTo(new CatalogListingChange(ID, 8L, "UNPUBLISHED", "VERIFIED"));
        }

        @Test
        @DisplayName("空白下架原因不会进入审计用例")
        void refusesBlankReason() {
            assertThatThrownBy(() -> port.unpublishListing(ID, 7L, " ", CITY, ADMIN))
                    .isInstanceOf(BusinessException.class);

            verifyNoInteractions(listings);
        }

        @Test
        @DisplayName("专区发布核对指定城市，使用原用例返回的发布状态和版本")
        void publishesCollection() {
            var detail = new AdminCollectionDetail(ID, "cd", "daily", "每日", "说明", null,
                    RuleMode.MANUAL, 1, PublishStatus.PUBLISHED, 5L, List.of(), List.of());
            when(collections.setPublished(ID, 4L, true, "cd", ADMIN)).thenReturn(detail);

            assertThat(port.setCollectionPublished(ID, 4L, true, "cd", ADMIN))
                    .isEqualTo(new CatalogCollectionBrief(ID, "cd", "daily", "每日", "PUBLISHED", 5L));
        }
    }

    @Nested
    @DisplayName("按城市授权的档案审核")
    class Review {
        @Test
        @DisplayName("审核统计按当前操作者和授权城市查询")
        void scopesStats() {
            when(reviews.stats(REVIEWER, CITY)).thenReturn(new ListingReviewStats(3, 2, 1));

            assertThat(port.reviewStats(REVIEWER, CITY)).isEqualTo(new CatalogReviewStatsSnapshot(3, 2, 1));
        }

        @Test
        @DisplayName("审核队列只取本城待核验档案，不经管理员检索")
        void limitsQueueToPending() {
            when(reviews.queue(REVIEWER, CITY, ComplianceStatus.PENDING, null, null, PAGE))
                    .thenReturn(new PageResult<>(List.of(ROW), PAGE, 6));

            PageResult<CatalogListingBrief> result = port.reviewQueue(REVIEWER, CITY, PAGE);

            assertThat(result.items()).extracting(CatalogListingBrief::id).containsExactly(ID);
            assertThat(result.totalElements()).isEqualTo(6);
            verifyNoInteractions(listings);
        }

        @Test
        @DisplayName("撤销核验通过本城审核用例同步下架")
        void revokesVerification() {
            when(reviews.revoke(REVIEWER, CITY, ID, 7L, "撤回授权"))
                    .thenReturn(new ListingChangeResult(ID, 8L, PublishStatus.UNPUBLISHED, ComplianceStatus.REVOKED));

            assertThat(port.revokeListingVerification(REVIEWER, CITY, ID, 7L, "撤回授权"))
                    .isEqualTo(new CatalogListingChange(ID, 8L, "UNPUBLISHED", "REVOKED"));
        }
    }
}
