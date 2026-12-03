package com.studentunion.catalog.web.admin.listing.input;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.admin.listing.ListingRevision;
import com.studentunion.catalog.domain.listing.DistrictId;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.shared.domain.CityCode;

/** 只允许整包映射可编辑资料，审核、发布及私有媒体字段由独立用例管理。 */
final class ListingInputs {
    private ListingInputs() {
    }

    static ListingRevision revision(String city, UUID district, ListingProfile profile, @Nullable List<OfferInput> offers,
            @Nullable List<ContactInput> contacts, @Nullable List<PublicMediaInput> covers, @Nullable Set<UUID> tagIds) {
        return new ListingRevision(new CityCode(city), new DistrictId(district), profile,
                map(offers, OfferInput::toOffer), map(contacts, ContactInput::toContact),
                map(covers, PublicMediaInput::toCover), tagIds == null ? Set.of() : Set.copyOf(tagIds));
    }

    private static <T, R> Set<R> map(@Nullable List<T> values, Function<T, R> mapper) {
        return values == null ? Set.of() : values.stream().map(mapper).collect(Collectors.toUnmodifiableSet());
    }
}
