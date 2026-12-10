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

/**
 * 仅向获准运营或审核该城市的主体提供完整档案，会员实拍只展示受保护文件的元数据。
 *
 * @param id 档案的稳定标识，展示编号变更后仍指向同一档案
 * @param cityCode 档案所属城市代码，与展示编号共同确定公开导航目标
 * @param displayCode 档案在所属城市当前使用的展示编号，用于生成详情路径
 * @param districtId 档案所在行政区的标识，须与档案归属同城
 * @param stageName 档案对外展示的花名
 * @param landmark 供访客辨认位置的公开地标文案
 * @param profileSummary 用于档案公开介绍的摘要文案
 * @param age 主体填报的周岁年龄，提供时至少 18 岁，草稿可为空，核验通过前必须补齐
 * @param serviceDescription 随档案一同送审的服务说明，供详情页展示
 * @param verifiedBadge 当前公开资料是否展示认证徽标，人工合规核验另行记录
 * @param heightCm 获准展示的身高（厘米），必须为正整数，未提供时为空
 * @param weightDescription 获准展示的体重描述，最多 80 个 Unicode 码点，未提供时为空
 * @param cupDescription 获准展示的罩杯描述，最多 40 个 Unicode 码点，未提供时为空
 * @param publicVerifiedOn 获准公开的认证日历日期，不含时刻或时区，未提供时为空
 * @param availabilityStatus 档案的营业状态，与发布和合规核验分别维护
 * @param publishStatus 工作台记录的发布状态，区分草稿、已发布及已撤下
 * @param complianceStatus 档案本版资料的合规核验结论，决定能否发布
 * @param complianceVerifiedAt 最近一次核验的 UTC 时刻，尚未核验或修订后待重新核验时为空
 * @param complianceVerifiedBy 同次核验的服务端主体标识，仅供获授权工作台查看，没有核验记录时为空
 * @param publishedAt 最近一次发布的 UTC 时刻，从未发布时为空
 * @param offers 档案的报价档位，各档按原币种保留整数金额
 * @param contacts 档案获准展示的联系入口，包括当前停用的渠道
 * @param publicMedia 属于公开图库的媒体集合，可用于卡片封面及详情轮播
 * @param memberMedia 受保护实拍的标识、类型与顺序，文件读取还须单独鉴权
 * @param tagIds 为档案登记的标签字典标识集合
 * @param aliases 与档案同城的曾用编号集合，改号后可由历史路径解析至当前编号
 * @param version 当前聚合的持久化版本，客户端修订同一对象时以此值校验并发更新
 */
public record AdminListingDetail(
        UUID id,
        String cityCode,
        String displayCode,
        UUID districtId,
        String stageName,
        String landmark,
        String profileSummary,
        @Nullable Integer age,
        String serviceDescription,
        boolean verifiedBadge,
        @Nullable Integer heightCm,
        @Nullable String weightDescription,
        @Nullable String cupDescription,
        @Nullable LocalDate publicVerifiedOn,
        AvailabilityStatus availabilityStatus,
        PublishStatus publishStatus,
        ComplianceStatus complianceStatus,
        @Nullable Instant complianceVerifiedAt,
        @Nullable String complianceVerifiedBy,
        @Nullable Instant publishedAt,
        List<ListingOffer> offers,
        List<ListingContact> contacts,
        List<ListingMedia> publicMedia,
        List<MemberMediaDescriptor> memberMedia,
        Set<UUID> tagIds,
        Set<String> aliases,
        long version) {

    /** 以一次聚合快照构造工作台详情，子集合与数据库排序约定一致。 */
    public static AdminListingDetail from(Listing listing) {
        ListingProfile profile = listing.profile();
        List<ListingMedia> media = listing.media().stream()
                .sorted(Comparator.comparingInt(ListingMedia::sortOrder).thenComparing(ListingMedia::id)).toList();
        List<ListingMedia> covers = media.stream().filter(m -> m.accessLevel() == AccessLevel.PUBLIC).toList();
        List<MemberMediaDescriptor> shots = media.stream().filter(m -> m.accessLevel() == AccessLevel.MEMBER_ONLY)
                .map(m -> new MemberMediaDescriptor(m.id(), m.mediaType().name(),
                        m.privateThumbnail(), m.sortOrder()))
                .toList();
        return new AdminListingDetail(
                listing.id(),
                listing.cityCode().value(),
                listing.displayCode(),
                listing.districtId(),

                profile.stageName(),
                profile.landmark(),
                profile.profileSummary(),
                profile.age(),
                profile.serviceDescription(),
                profile.verifiedBadge(),

                profile.heightCm(),
                profile.weightDescription(),
                profile.cupDescription(),
                profile.publicVerifiedOn(),

                listing.availabilityStatus(),
                listing.publishStatus(),
                listing.complianceStatus(),
                listing.complianceVerifiedAt(),
                listing.complianceVerifiedBy(),
                listing.publishedAt(),

                listing.offers().stream().sorted(Comparator.comparingInt(ListingOffer::sortOrder)
                        .thenComparing(ListingOffer::id)).toList(),
                listing.contacts().stream().sorted(Comparator.comparingInt(ListingContact::sortOrder)
                        .thenComparing(ListingContact::id)).toList(),
                covers,
                shots,
                listing.tagIds(),
                listing.aliasCodes(),

                Objects.requireNonNull(listing.version()));
    }
}
