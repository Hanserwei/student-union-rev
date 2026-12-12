package com.studentunion.catalog.application.detail;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.application.browse.TagSummary;
import com.studentunion.region.DistrictSummary;

/**
 * 匿名档案详情仅含公开轮播；会员实拍只提供数量。
 *
 * @param id 档案的稳定标识，展示编号变更后仍指向同一档案
 * @param displayCode 档案在所属城市当前使用的展示编号，用于生成详情路径
 * @param stageName 档案对外展示的花名
 * @param district 档案所属行政区的公开摘要，保留既有地址可解释性
 * @param landmark 供访客辨认位置的公开地标文案
 * @param availabilityStatus 档案的营业状态，与发布和合规核验分别维护
 * @param verifiedBadge 当前公开资料是否展示认证徽标，人工合规核验另行记录
 * @param profileSummary 用于档案公开介绍的摘要文案
 * @param age 获准展示的周岁年龄，未提供时为空
 * @param serviceDescription 随档案一同送审的服务说明，供详情页展示
 * @param minPriceAmount 人民币档位的最低报价（整元），没有人民币档位时为空
 * @param publishedAt 档案最近一次进入公开状态的 UTC 时刻
 * @param tags 随档案展示的已启用标签，按字典展示顺序排列
 * @param offers 档案的报价档位，各档按原币种保留整数金额
 * @param contacts 档案获准展示的联系入口，包括当前停用的渠道
 * @param media 面向访客的公开轮播媒体，按运营顺序排列
 * @param realShotCount 该档案受保护的会员实拍数量，公开详情仅返回计数
 * @param heightCm 获准展示的身高（厘米），必须为正整数，未提供时为空
 * @param weightDescription 获准展示的体重描述，最多 80 个 Unicode 码点，未提供时为空
 * @param cupDescription 获准展示的罩杯描述，最多 40 个 Unicode 码点，未提供时为空
 * @param publicVerifiedOn 获准公开的认证日历日期，不含时刻或时区，未提供时为空
 */
public record ListingDetailResponse(
        UUID id,
        String displayCode,
        String stageName,
        DistrictSummary district,
        String landmark,
        AvailabilityStatus availabilityStatus,
        boolean verifiedBadge,
        String profileSummary,
        @Nullable Integer age,
        String serviceDescription,
        @Nullable Integer minPriceAmount,
        Instant publishedAt,
        List<TagSummary> tags,
        List<OfferResponse> offers,
        List<ContactResponse> contacts,
        List<ListingMediaResponse> media,
        long realShotCount,
        @Nullable Integer heightCm,
        @Nullable String weightDescription,
        @Nullable String cupDescription,
        @Nullable LocalDate publicVerifiedOn) {
}
