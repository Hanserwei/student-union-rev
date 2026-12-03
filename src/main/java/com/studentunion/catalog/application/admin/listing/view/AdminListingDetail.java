package com.studentunion.catalog.application.admin.listing.view;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.application.detail.MemberMediaDescriptor;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.domain.profile.ListingContact;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.ListingOffer;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.shared.domain.AccessLevel;

/** 经运营或城市审核授权后才可交付的完整资料；历史会员素材的源站地址始终留在服务端。 */
public record AdminListingDetail(UUID id, String cityCode, String displayCode, UUID districtId, String stageName,
        String landmark, String profileSummary, @Nullable Integer age, String serviceDescription, boolean verifiedBadge,
        @Nullable Integer heightCm, @Nullable String weightDescription, @Nullable String cupDescription,
        @Nullable LocalDate publicVerifiedOn, AvailabilityStatus availabilityStatus, PublishStatus publishStatus,
        ComplianceStatus complianceStatus, @Nullable Instant complianceVerifiedAt, @Nullable String complianceVerifiedBy,
        @Nullable Instant publishedAt, List<ListingOffer> offers, List<ListingContact> contacts,
        List<ListingMedia> publicMedia, List<MemberMediaDescriptor> memberMedia, Set<UUID> tagIds,
        Set<String> aliases, long version) {

    /** 以一次聚合快照构造工作台详情，子集合与数据库排序约定一致。 */
    public static AdminListingDetail from(Listing listing) {
        ListingProfile profile = listing.profile();
        List<ListingMedia> media = listing.media().stream()
                .sorted(Comparator.comparingInt(ListingMedia::sortOrder).thenComparing(ListingMedia::id)).toList();
        List<ListingMedia> covers = media.stream().filter(m -> m.accessLevel() == AccessLevel.PUBLIC).toList();
        List<MemberMediaDescriptor> shots = media.stream().filter(m -> m.accessLevel() == AccessLevel.MEMBER_ONLY)
                .map(m -> new MemberMediaDescriptor(m.id(), m.mediaType().name(),
                        m.privateThumbnail() || m.thumbnailUrl() != null, m.sortOrder())).toList();
        return new AdminListingDetail(listing.id(), listing.cityCode().value(), listing.displayCode(),
                listing.districtId(), profile.stageName(), profile.landmark(), profile.profileSummary(), profile.age(),
                profile.serviceDescription(), profile.verifiedBadge(), profile.heightCm(), profile.weightDescription(),
                profile.cupDescription(), profile.publicVerifiedOn(), listing.availabilityStatus(), listing.publishStatus(),
                listing.complianceStatus(), listing.complianceVerifiedAt(), listing.complianceVerifiedBy(),
                listing.publishedAt(), listing.offers().stream().sorted(Comparator.comparingInt(ListingOffer::sortOrder)
                        .thenComparing(ListingOffer::id)).toList(),
                listing.contacts().stream().sorted(Comparator.comparingInt(ListingContact::sortOrder)
                        .thenComparing(ListingContact::id)).toList(), covers, shots, listing.tagIds(),
                listing.aliasCodes(), Objects.requireNonNull(listing.version()));
    }
}
