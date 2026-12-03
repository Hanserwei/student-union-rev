package com.studentunion.catalog.web.admin.listing.input;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.admin.listing.ListingRevision;
import com.studentunion.catalog.domain.profile.ListingProfile;

/** 全量修订声明目标城市、行政区和上次读取的版本。 */
public record ListingUpdateRequest(@NotBlank String cityCode, @NotNull @PositiveOrZero Long expectedVersion,
        @NotNull UUID districtId, @NotNull @Valid ListingProfile profile, @Nullable List<@NotNull @Valid OfferInput> offers,
        @Nullable List<@NotNull @Valid ContactInput> contacts, @Nullable List<@NotNull @Valid PublicMediaInput> publicMedia,
        @Nullable Set<@NotNull UUID> tagIds) {

    /** 转换已验证的业务字段，子资源标识统一由服务端分配。 */
    public ListingRevision revision() {
        return ListingInputs.revision(cityCode, districtId, profile, offers, contacts, publicMedia, tagIds);
    }
}
