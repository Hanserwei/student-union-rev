package com.studentunion.catalog.application.admin.listing;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.ListingPendingReviewEvent;
import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.domain.listing.DistrictId;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.domain.listing.ListingRepository;
import com.studentunion.catalog.domain.listing.ReviewFindings;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.catalog.infrastructure.admin.listing.AdminListingReader;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("档案进入待核验队列的事务事件")
class ListingPendingReviewEventTests {
    private static final CityCode CITY = new CityCode("cd");
    private static final DistrictId DISTRICT = new DistrictId(UUID.randomUUID());
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final ReviewFindings CONFIRMED = new ReviewFindings(true, true);

    private final ListingRepository repository = mock();
    private final AdminAuditRecorder audit = mock();
    private final AdminListingReader reader = mock();
    private final List<Object> events = new ArrayList<>();
    private final ListingWorkspace workspace = new ListingWorkspace(repository, audit, CLOCK);
    private final ListingAdministration listings = new ListingAdministration(workspace, mock(RegionQueryPort.class),
            reader, CLOCK);

    @BeforeEach
    void preparePersistence() {
        when(reader.allTagsExist(Set.of())).thenReturn(true);
        when(repository.save(any(Listing.class))).thenAnswer(invocation -> {
            Listing listing = invocation.getArgument(0);
            // 模拟 JDBC 在首次保存时分配版本，随后每次保存推进版本。
            Long version = listing.version();
            ReflectionTestUtils.setField(listing, "version", version == null ? 0L : version + 1);
            events.addAll(listing.domainEvents());
            listing.clearEvents();
            return listing;
        });
    }

    @Test
    @DisplayName("新建待核验档案只发布一次通知，携带当前编号、花名和业务时钟")
    void notifiesOnCreation() {
        ListingChangeResult saved = listings.create("A1", revision(), ADMIN);

        assertNotification(saved.id(), "A1", "新花名");
    }

    @ParameterizedTest
    @EnumSource(value = ComplianceStatus.class, names = {"VERIFIED", "REVOKED"})
    @DisplayName("整包修订从已核验或已撤销回到待审时使用新资料通知")
    void notifiesOnResubmission(ComplianceStatus status) {
        Listing listing = existingListing();
        listing.verifyCompliance(ADMIN, CONFIRMED, NOW);
        if (status == ComplianceStatus.REVOKED) {
            listing.revokeCompliance();
        }

        listings.update(listing.id(), 3L, revision(), ADMIN);

        assertNotification(listing.id(), "A1", "新花名");
    }

    @Test
    @DisplayName("待审中补充资料不重复通知")
    void pendingRevisionStaysInQueue() {
        Listing listing = existingListing();

        listings.update(listing.id(), 3L, revision(), ADMIN);

        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("改号触发重审时通知使用新编号")
    void notifiesOnRename() {
        Listing listing = existingListing();
        listing.verifyCompliance(ADMIN, CONFIRMED, NOW);

        listings.rename(listing.id(), 3L, "B2", CITY, ADMIN);

        assertNotification(listing.id(), "B2", "原花名");
    }

    @Test
    @DisplayName("同一次批量移除多张实拍只触发一条档案重审通知")
    void notifiesOnceOnMediaRemoval() {
        Listing listing = existingListing();
        List<UUID> ids = List.of(UUID.randomUUID(), UUID.randomUUID());
        ids.forEach(id -> listing.addMemberMedia(new ListingMedia(id, AccessLevel.MEMBER_ONLY, MediaType.IMAGE,
                null, null, 0, false)));
        listing.verifyCompliance(ADMIN, CONFIRMED, NOW);
        var shots = new ListingRealShots(workspace, mock(MemberMediaStorage.class));

        shots.removeBatch(listing.id(), 3L, ids, CITY, ADMIN);

        assertNotification(listing.id(), "A1", "原花名");
    }

    @Test
    @DisplayName("调整待审档案的营业状态不产生送审通知")
    void ignoresAvailabilityChanges() {
        Listing listing = existingListing();

        listings.availability(listing.id(), 3L, AvailabilityStatus.OPEN, CITY, ADMIN);

        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("审计异常向外抛出并停止后续调用，聚合保存时已登记一次事件")
    void propagatesAuditFailureAfterSaving() {
        doThrow(IllegalStateException.class).when(audit)
                .record(eq(ADMIN), eq(CatalogAudit.LISTING_CREATED), anyString(), eq(CITY), isNull(), anyMap());

        assertThatThrownBy(() -> listings.create("A1", revision(), ADMIN)).isInstanceOf(IllegalStateException.class);

        assertThat(events).hasSize(1);
    }

    private Listing existingListing() {
        Listing listing = Listing.draft(CITY, "A1", DISTRICT, profile("原花名"));
        ReflectionTestUtils.setField(listing, "version", 3L);
        when(repository.findByIdAndCityCode(listing.id(), CITY)).thenReturn(Optional.of(listing));
        return listing;
    }

    private static ListingRevision revision() {
        return new ListingRevision(CITY, DISTRICT, profile("新花名"), Set.of(), Set.of(), Set.of(), Set.of());
    }

    private static ListingProfile profile(String stageName) {
        return new ListingProfile(stageName, "中心", "资料", 25, "说明", false, null, null, null, null);
    }

    private void assertNotification(UUID id, String displayCode, String stageName) {
        assertThat(events).singleElement().isInstanceOfSatisfying(ListingPendingReviewEvent.class, event -> {
            assertThat(event.eventId()).isNotNull().isNotEqualTo(id);
            assertThat(event.listingId()).isEqualTo(id);
            assertThat(event.cityCode()).isEqualTo(CITY);
            assertThat(event.displayCode()).isEqualTo(displayCode);
            assertThat(event.stageName()).isEqualTo(stageName);
            assertThat(event.occurredAt()).isEqualTo(NOW);
        });
    }
}
