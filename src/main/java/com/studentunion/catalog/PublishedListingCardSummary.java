package com.studentunion.catalog;

import java.util.UUID;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/**
 * 已通过发布与成年合规审核的档案卡片。封面限于 PUBLIC 媒体，暂无人民币报价时起步价为空。
 *
 * @param listingId 档案的稳定标识，展示编号变更后仍指向同一档案
 * @param cityCode 档案所属城市代码，与展示编号共同确定公开导航目标
 * @param displayCode 档案在所属城市当前使用的展示编号，用于生成详情路径
 * @param stageName 档案对外展示的花名
 * @param districtName 档案所属行政区的展示名称，行政区停用后仍可用于定位
 * @param landmark 供访客辨认位置的公开地标文案
 * @param coverThumbnailUrl 按公开媒体顺序选择的封面地址，没有可用封面时为空
 * @param minPriceAmount 人民币档位的最低报价（整元），没有人民币档位时为空
 * @param availabilityStatus 档案的营业状态，与发布和合规核验分别维护
 * @param verifiedBadge 当前公开资料是否展示认证徽标，人工合规核验另行记录
 * @param tags 随档案展示的已启用标签，按字典展示顺序排列
 */
public record PublishedListingCardSummary(
        UUID listingId,
        String cityCode,
        String displayCode,
        String stageName,
        String districtName,
        String landmark,
        @Nullable String coverThumbnailUrl,
        @Nullable Integer minPriceAmount,
        AvailabilityStatus availabilityStatus,
        boolean verifiedBadge,
        List<PublishedListingTag> tags) {

    /** 对客户端可打开的封面复用车库的 HTTPS 链接约束。 */
    public PublishedListingCardSummary {
        tags = List.copyOf(tags);
        if (coverThumbnailUrl != null) {
            coverThumbnailUrl = new ExternalUrl(coverThumbnailUrl).value();
        }
    }
}
