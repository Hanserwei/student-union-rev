package com.studentunion.catalog.web.admin.listing.input;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.application.admin.listing.ListingRevision;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.shared.jdbc.AggregateVersions;

/** 创建时仅提交显式城市及待审核资料。 */
public record ListingDraftRequest(@NotBlank String cityCode, @NotBlank String displayCode,
        @NotNull UUID districtId, @NotNull @Valid ListingProfile profile, @Nullable List<@NotNull @Valid OfferInput> offers,
        @Nullable List<@NotNull @Valid ContactInput> contacts, @Nullable List<@NotNull @Valid PublicMediaInput> publicMedia,
        @Nullable Set<@NotNull UUID> tagIds, @Nullable Long expectedVersion) {

    /** 转换已验证的业务字段，子资源标识统一由服务端分配。 */
    public ListingRevision revision() {
        AggregateVersions.requireNew(expectedVersion);
        return ListingInputs.revision(cityCode, districtId, profile, offers, contacts, publicMedia, tagIds);
    }
}
