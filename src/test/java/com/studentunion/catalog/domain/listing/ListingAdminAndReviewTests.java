package com.studentunion.catalog.domain.listing;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("档案运营变更与合规核验")
class ListingAdminAndReviewTests {
    private static final CurrentUser REVIEWER = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.REVIEWER));
    private static final Instant NOW = Instant.parse("2026-06-01T00:00:00Z");
    private static final DistrictId DISTRICT = new DistrictId(UUID.randomUUID());

    @Test
    @DisplayName("快捷切换营业不撤销核验与发布")
    void availabilityPreservesApproval() {
        Listing listing = draft();
        publish(listing);
        listing.changeAvailability(AvailabilityStatus.OPEN);

        assertThat(listing.publishStatus()).isEqualTo(PublishStatus.PUBLISHED);
        assertThat(listing.complianceStatus()).isEqualTo(ComplianceStatus.VERIFIED);
    }

    @Test
    @DisplayName("最新公开封面提交重审时保留现有会员实拍")
    void replacePublicCovers() {
        Listing listing = draft();
        ListingMedia shot = shot();
        listing.addMemberMedia(shot);
        publish(listing);

        listing.replacePublicMedia(Set.of());
        assertThat(listing.media()).containsExactly(shot);
        assertPending(listing);
    }

    @Test
    @DisplayName("新增的实拍需要重新确认授权")
    void attachInvalidatesApproval() {
        Listing listing = draft();
        publish(listing);

        listing.addMemberMedia(shot());
        assertPending(listing);
    }

    @Test
    @DisplayName("移除已核验实拍同样需要重审")
    void removeInvalidatesApproval() {
        Listing listing = draft();
        ListingMedia shot = shot();
        listing.addMemberMedia(shot);
        publish(listing);

        listing.removeMemberMedia(shot.id());
        assertPending(listing);
    }

    @ParameterizedTest
    @CsvSource({"false,true,true", "true,false,true", "true,true,false"})
    @DisplayName("缺少任一人工确认时不可签发核验结论")
    void incompleteFindings(boolean adult, boolean lawful, boolean authorized) {
        Listing listing = draft();
        assertThatThrownBy(() -> listing.verifyCompliance(REVIEWER, new ReviewFindings(adult, lawful, authorized), NOW))
                .isInstanceOf(ConflictException.class);
    }

    private static void assertPending(Listing listing) {
        assertThat(listing.publishStatus()).isEqualTo(PublishStatus.UNPUBLISHED);
        assertThat(listing.complianceStatus()).isEqualTo(ComplianceStatus.PENDING);
        assertThatThrownBy(() -> listing.publish(NOW)).isInstanceOf(ConflictException.class);
    }

    private static Listing draft() {
        return Listing.draft(new CityCode("cd"), "B1", DISTRICT,
                new ListingProfile("示例", "中心", "待核验资料", 23, "服务说明", false, null, null, null, null));
    }

    private static void publish(Listing listing) {
        listing.verifyCompliance(REVIEWER, new ReviewFindings(true, true, true), NOW);
        listing.publish(NOW);
    }

    private static ListingMedia shot() {
        return new ListingMedia(UUID.randomUUID(), AccessLevel.MEMBER_ONLY, MediaType.IMAGE, null, null, 0, false);
    }
}
