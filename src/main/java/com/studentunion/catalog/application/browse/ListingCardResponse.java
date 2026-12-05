package com.studentunion.catalog.application.browse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.shared.domain.ExternalUrl;

/**
 * 可匿名展示的档案卡片；封面只能来自公开媒体。
 *
 * @param id 档案的稳定标识，展示编号变更后仍指向同一档案
 * @param displayCode 档案在所属城市当前使用的展示编号，用于生成详情路径
 * @param stageName 档案对外展示的花名
 * @param coverThumbnailUrl 按公开媒体顺序选择的封面地址，没有可用封面时为空
 * @param minPriceAmount 人民币档位的最低报价（整元），没有人民币档位时为空
 * @param districtName 档案所属行政区的展示名称，行政区停用后仍可用于定位
 * @param landmark 供访客辨认位置的公开地标文案
 * @param availabilityStatus 档案的营业状态，与发布和合规核验分别维护
 * @param verifiedBadge 当前公开资料是否展示认证徽标，人工合规核验另行记录
 * @param tags 随档案展示的已启用标签，按字典展示顺序排列
 * @param publishedAt 档案最近一次进入公开状态的 UTC 时刻
 */
public record ListingCardResponse(
        UUID id,
        String displayCode,
        String stageName,
        @Nullable String coverThumbnailUrl,
        @Nullable Integer minPriceAmount,
        String districtName,
        String landmark,
        AvailabilityStatus availabilityStatus,
        boolean verifiedBadge,
        List<TagSummary> tags,
        Instant publishedAt) {

    /** 保留公开标签快照并校验用于卡片展示的缩略图地址。 */
    public ListingCardResponse {
        if (coverThumbnailUrl != null) {
            coverThumbnailUrl = new ExternalUrl(coverThumbnailUrl).value();
        }
        tags = List.copyOf(tags);
    }
}
