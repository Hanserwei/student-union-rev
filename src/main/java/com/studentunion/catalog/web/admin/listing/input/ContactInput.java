package com.studentunion.catalog.web.admin.listing.input;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.domain.profile.ContactChannel;
import com.studentunion.catalog.domain.profile.ListingContact;

/** 对外联系方式保留领域既有的 HTTPS 与可用状态约束。 */
public record ContactInput(@NotNull ContactChannel channel, @NotBlank String displayLabel, @Nullable String externalUrl,
        boolean available, int sortOrder) {

    ListingContact toContact() {
        return new ListingContact(UUID.randomUUID(), channel, displayLabel, externalUrl, available, sortOrder);
    }
}
