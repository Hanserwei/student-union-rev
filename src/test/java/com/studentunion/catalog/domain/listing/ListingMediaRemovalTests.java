package com.studentunion.catalog.domain.listing;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("档案聚合内的部分实拍删除")
class ListingMediaRemovalTests {
    private final Listing listing = Listing.draft(new CityCode("cd"), "A1", new DistrictId(UUID.randomUUID()),
            new ListingProfile("花名", "中心", "资料", 25, "简介", false, null, null, null, null));
    private final ListingMedia cover = new ListingMedia(UUID.randomUUID(), AccessLevel.PUBLIC, MediaType.IMAGE,
            "https://example.org/cover", null, 0, false);
    private final ListingMedia first = shot();
    private final ListingMedia second = shot();
    private final ListingMedia retained = shot();

    @BeforeEach
    void verifyMedia() {
        listing.replaceMedia(Set.of(cover, first, second, retained));
        var reviewer = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.REVIEWER));
        listing.verifyCompliance(reviewer, new ReviewFindings(true, true, true), Instant.EPOCH);
        listing.publish(Instant.EPOCH);
    }

    @Test
    @DisplayName("成功删除选中的会员实拍时使核验失效并撤下档案，保留其余素材")
    void invalidatesApproval() {
        listing.removeMemberMedia(List.of(first.id(), second.id()));

        assertThat(listing.media()).containsExactlyInAnyOrder(cover, retained);
        assertThat(listing.complianceStatus()).isEqualTo(ComplianceStatus.PENDING);
        assertThat(listing.publishStatus()).isEqualTo(PublishStatus.UNPUBLISHED);
    }

    @Test
    @DisplayName("请求混入公开封面时完整保留媒体与已发布核验结论")
    void rejectsCoverAtomically() {
        assertThatThrownBy(() -> listing.removeMemberMedia(List.of(first.id(), cover.id())))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThat(listing.media()).containsExactlyInAnyOrder(cover, first, second, retained);
        assertThat(listing.complianceStatus()).isEqualTo(ComplianceStatus.VERIFIED);
        assertThat(listing.publishStatus()).isEqualTo(PublishStatus.PUBLISHED);
    }

    static Stream<List<UUID>> invalidIds() {
        UUID id = UUID.randomUUID();
        return Stream.of(List.of(), List.of(id, id), Arrays.asList(id, null),
                IntStream.range(0, 51).mapToObj(i -> new UUID(0, i)).toList());
    }

    @ParameterizedTest
    @MethodSource("invalidIds")
    @DisplayName("数量越界、缺失或重复的标识使整次删除无效")
    void rejectsMalformedSelection(List<UUID> ids) {
        assertThatThrownBy(() -> listing.removeMemberMedia(ids)).isInstanceOf(BusinessException.class);

        assertThat(listing.media()).containsExactlyInAnyOrder(cover, first, second, retained);
    }

    private static ListingMedia shot() {
        return new ListingMedia(UUID.randomUUID(), AccessLevel.MEMBER_ONLY, MediaType.IMAGE, null, null, 0, true);
    }
}
