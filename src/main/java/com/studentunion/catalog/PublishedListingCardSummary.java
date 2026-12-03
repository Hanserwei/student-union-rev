package com.studentunion.catalog;

import java.util.UUID;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/** 已通过发布与成年合规审核的档案卡片。封面限于 PUBLIC 媒体，暂无人民币报价时起步价为空。 */
public record PublishedListingCardSummary(UUID listingId, String cityCode, String displayCode, String stageName,
        String districtName, String landmark, @Nullable String coverThumbnailUrl, @Nullable Integer minPriceAmount,
        AvailabilityStatus availabilityStatus, boolean verifiedBadge, List<PublishedListingTag> tags) {

    /** 对客户端可打开的封面复用车库的 HTTPS 链接约束。 */
    public PublishedListingCardSummary {
        tags = List.copyOf(tags);
        if (coverThumbnailUrl != null) {
            coverThumbnailUrl = new ExternalUrl(coverThumbnailUrl).value();
        }
    }
}
