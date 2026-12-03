package com.studentunion.catalog.application.browse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.shared.domain.ExternalUrl;

/** 可匿名展示的档案卡片；封面只能来自公开媒体。 */
public record ListingCardResponse(UUID id, String displayCode, String stageName, @Nullable String coverThumbnailUrl,
        @Nullable Integer minPriceAmount, String districtName, String landmark, AvailabilityStatus availabilityStatus,
        boolean verifiedBadge, List<TagSummary> tags, Instant publishedAt) {

    /** 保留公开标签快照并校验用于卡片展示的缩略图地址。 */
    public ListingCardResponse {
        if (coverThumbnailUrl != null) {
            coverThumbnailUrl = new ExternalUrl(coverThumbnailUrl).value();
        }
        tags = List.copyOf(tags);
    }
}
