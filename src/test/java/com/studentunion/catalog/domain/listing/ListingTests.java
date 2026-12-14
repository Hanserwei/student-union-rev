package com.studentunion.catalog.domain.listing;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.ListingOffer;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("档案发布和合规核验约束")
class ListingTests {

    private static final ReviewFindings CONFIRMED = new ReviewFindings(true, true);
    private static final CurrentUser REVIEWER = new CurrentUser("reviewer", Set.of(ActorRole.REVIEWER));
    private static final Instant NOW = Instant.parse("2026-01-02T03:00:00Z");
    private static final DistrictId DISTRICT = new DistrictId(UUID.randomUUID());

    @Test
    @DisplayName("待核验资料无法直接发布")
    void rejectsPendingPublication() {
        Listing listing = draft(21);

        assertThatThrownBy(() -> listing.publish(NOW)).isInstanceOf(ConflictException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, 17, 18})
    @DisplayName("合法且已获授权的资料可以发布，无需提供年龄或达到年龄门槛")
    void publishesConfirmedProfile(@Nullable Integer age) {
        Listing listing = draft(age);
        listing.verifyCompliance(REVIEWER, CONFIRMED, NOW);

        listing.publish(NOW);

        assertThat(listing.publishStatus()).isEqualTo(PublishStatus.PUBLISHED);
    }

    @Test
    @DisplayName("撤销核验同步撤下已发布档案")
    void revocationUnpublishes() {
        Listing listing = published();

        listing.revokeCompliance();

        assertThat(listing.publishStatus()).isEqualTo(PublishStatus.UNPUBLISHED);
        assertThat(listing.complianceStatus()).isEqualTo(ComplianceStatus.REVOKED);
        assertThatThrownBy(() -> listing.publish(NOW)).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("公开资料编辑后必须重新获得核验")
    void editingInvalidatesApproval() {
        Listing listing = published();

        listing.reviseProfile(DISTRICT, profile(25));

        assertThat(listing.publishStatus()).isEqualTo(PublishStatus.UNPUBLISHED);
        assertThat(listing.complianceStatus()).isEqualTo(ComplianceStatus.PENDING);
        assertThatThrownBy(() -> listing.publish(NOW)).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("可选的周岁年龄不能是负数")
    void rejectsNegativeAge() {
        assertThatThrownBy(() -> draft(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"false,true", "true,false", "false,false"})
    @DisplayName("未填年龄的档案仍须确认内容合法和发布授权")
    void requiresAllFindings(boolean lawful, boolean consent) {
        Listing listing = draft(null);
        var findings = new ReviewFindings(lawful, consent);

        assertThatThrownBy(() -> listing.verifyCompliance(REVIEWER, findings, NOW))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("会员不能签发合规结论")
    void requiresReviewerRole() {
        Listing listing = draft(23);
        var member = new CurrentUser("member", Set.of(ActorRole.MEMBER));

        assertThatThrownBy(() -> listing.verifyCompliance(member, CONFIRMED, NOW))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("私有审核凭证不能加入档案媒体")
    void rejectsReviewEvidence() {
        assertThatThrownBy(() -> new ListingMedia(UUID.randomUUID(), AccessLevel.PRIVATE_REVIEW_EVIDENCE,
                MediaType.IMAGE, "https://example.org/review", null, 0, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"https://example.org/original,", ",https://example.org/thumbnail"})
    @DisplayName("会员实拍的原件与缩略图只能通过私有文件交付")
    void rejectsPublicSourcesForMemberMedia(@Nullable String url, @Nullable String thumbnailUrl) {
        assertThatThrownBy(() -> new ListingMedia(UUID.randomUUID(), AccessLevel.MEMBER_ONLY,
                MediaType.IMAGE, url, thumbnailUrl, 0, true)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("起步价随档位重新计算，移除最后一个档位后置空")
    void derivesMinPrice() {
        Listing listing = draft(23);

        listing.replaceOffers(Set.of(offer(150), offer(120)));

        assertThat(listing.minPriceAmount()).isEqualTo(120);
        listing.replaceOffers(Set.of());
        assertThat(listing.minPriceAmount()).isNull();
    }

    @Test
    @DisplayName("只有外币档位时人民币起步价保持为空")
    void excludesForeignCurrencyFromIndexedPrice() {
        Listing listing = draft(21);
        var offer = new ListingOffer(UUID.randomUUID(), "海外体验", 15, "USD", 1, null, 0);

        listing.replaceOffers(Set.of(offer));

        assertThat(listing.minPriceAmount()).isNull();
    }

    @Test
    @DisplayName("未定义的 ISO 4217 币种不能用于报价")
    void rejectsUnknownCurrency() {
        assertThatThrownBy(() -> new ListingOffer(UUID.randomUUID(), "一般体验", 10, "ZZZ", 1, null, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Listing published() {
        Listing listing = draft(21);
        listing.verifyCompliance(REVIEWER, CONFIRMED, NOW);
        listing.publish(NOW);
        return listing;
    }

    @Test
    @DisplayName("批量历史路径忽略本号和重复项，非法项不会留下部分修改")
    void mergesLegacyCodesAtomically() {
        Listing listing = draft(21);
        listing.rememberLegacyCode("old");
        listing.rememberLegacyCodes(List.of("A01", "B01", "B01", "old"));

        assertThatThrownBy(() -> listing.rememberLegacyCodes(List.of("C01", "bad/path")))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(listing.aliasCodes()).containsExactlyInAnyOrder("old", "B01");
    }

    private static Listing draft(@Nullable Integer age) {
        return Listing.draft(new CityCode("cd"), "A01", DISTRICT, profile(age));
    }

    private static ListingProfile profile(@Nullable Integer age) {
        return new ListingProfile("示例", "文化中心", "公开资料", age, "服务说明", true, null, null, null, null);
    }

    private static ListingOffer offer(int amount) {
        return new ListingOffer(UUID.randomUUID(), "标准", amount, "CNY", 1, null, 0);
    }
}
