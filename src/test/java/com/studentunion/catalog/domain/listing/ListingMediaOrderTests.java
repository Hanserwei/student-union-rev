package com.studentunion.catalog.domain.listing;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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

@DisplayName("会员实拍的完整排列")
class ListingMediaOrderTests {
    private final Listing listing = Listing.draft(new CityCode("cd"), "A1", new DistrictId(UUID.randomUUID()),
            new ListingProfile("花名", "中心", "资料", 25, "简介", false, null, null, null, null));
    private final ListingMedia cover = new ListingMedia(UUID.randomUUID(), AccessLevel.PUBLIC, MediaType.IMAGE,
            "https://example.org/cover", null, 90, false);
    private final ListingMedia photo = new ListingMedia(UUID.randomUUID(), AccessLevel.MEMBER_ONLY, MediaType.IMAGE,
            null, null, 12, true);
    private final ListingMedia video = new ListingMedia(UUID.randomUUID(), AccessLevel.MEMBER_ONLY, MediaType.VIDEO,
            null, null, 5, false);

    @BeforeEach
    void publishVerifiedMedia() {
        listing.replaceMedia(Set.of(cover, photo, video));
        var reviewer = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.REVIEWER));
        listing.verifyCompliance(reviewer, new ReviewFindings(true, true, true), Instant.EPOCH);
        listing.publish(Instant.EPOCH);
    }

    @Test
    @DisplayName("完整重排仅更新实拍位置，保留公开封面、缩略图、核验与发布时间")
    void reordersExistingShots() {
        listing.reorderMemberMedia(List.of(video.id(), photo.id()));

        assertThat(listing.media()).containsExactlyInAnyOrder(cover, video.withSortOrder(0), photo.withSortOrder(1));
        assertThat(listing.complianceStatus()).isEqualTo(ComplianceStatus.VERIFIED);
        assertThat(listing.publishStatus()).isEqualTo(PublishStatus.PUBLISHED);
        assertThat(listing.publishedAt()).isEqualTo(Instant.EPOCH);
    }

    @Test
    @DisplayName("遗漏已有实拍不能借排序操作删除文件")
    void rejectsOmission() {
        assertThatThrownBy(() -> listing.reorderMemberMedia(List.of(photo.id()))).isInstanceOf(BusinessException.class);
        assertThat(listing.media()).containsExactlyInAnyOrder(photo, video, cover);
    }

    @Test
    @DisplayName("重复实拍标识不能占用多个位置")
    void rejectsDuplicates() {
        assertThatThrownBy(() -> listing.reorderMemberMedia(List.of(photo.id(), photo.id())))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("公开封面不能替换会员实拍")
    void rejectsReplacement() {
        assertThatThrownBy(() -> listing.reorderMemberMedia(List.of(photo.id(), cover.id())))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("其他档案或不存在的素材不能通过排序加入档案")
    void rejectsAddition() {
        assertThatThrownBy(() -> listing.reorderMemberMedia(List.of(photo.id(), video.id(), UUID.randomUUID())))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
