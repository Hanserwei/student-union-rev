package com.studentunion.catalog.domain.listing;

import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.domain.CatalogPath;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.profile.ListingContact;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.ListingOffer;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 人物档案是资料、报价、联系方式、媒体及审核结论的并发边界。公开资料变更后必须重新核验。 */
@Table("listing")
public final class Listing extends AuditedAggregate {

    @Id private final UUID id;
    private final CityCode cityCode;
    private String displayCode;
    @Embedded.Empty private DistrictId district;
    @Embedded.Empty private ListingProfile profile;

    private AvailabilityStatus availabilityStatus = AvailabilityStatus.RESTING;
    private PublishStatus publishStatus = PublishStatus.DRAFT;
    private ComplianceStatus complianceStatus = ComplianceStatus.PENDING;
    private @Nullable Instant complianceVerifiedAt;
    private @Nullable String complianceVerifiedBy;
    private @Nullable Instant publishedAt;
    private @Nullable Integer minPriceAmount;

    @MappedCollection(idColumn = "listing_id") private Set<ListingOffer> offers = Set.of();
    @MappedCollection(idColumn = "listing_id") private Set<ListingContact> contacts = Set.of();
    @MappedCollection(idColumn = "listing_id") private Set<ListingMedia> media = Set.of();
    @MappedCollection(idColumn = "listing_id") private Set<ListingTag> tags = Set.of();
    @MappedCollection(idColumn = "listing_id") private Set<ListingCodeAlias> aliases = Set.of();

    @PersistenceCreator
    private Listing(UUID id, CityCode cityCode, String displayCode, DistrictId district, ListingProfile profile) {
        this.id = Objects.requireNonNull(id, "档案标识");
        this.cityCode = Objects.requireNonNull(cityCode, "城市");
        this.displayCode = CatalogPath.displayCode(displayCode);
        this.district = Objects.requireNonNull(district, "行政区");
        this.profile = Objects.requireNonNull(profile, "公开资料");
    }

    /** 建立待核验草稿。首次保存使用预分配标识和空乐观锁版本。 */
    public static Listing draft(CityCode city, String displayCode, DistrictId district, ListingProfile profile) {
        return new Listing(UUID.randomUUID(), city, displayCode, district, profile);
    }

    /** 供仓储和同模块引用定位同一档案。 */
    public UUID id() {
        return id;
    }

    /** 返回当前版本资料的核验结论。 */
    public ComplianceStatus complianceStatus() {
        return complianceStatus;
    }

    /** 返回草稿、公开或已撤下的发布状态。 */
    public PublishStatus publishStatus() {
        return publishStatus;
    }

    /** 档位最低人民币整元价，缺少人民币报价时为空。 */
    public @Nullable Integer minPriceAmount() {
        return minPriceAmount;
    }

    /** 仅变更营业状态，已通过审核的资料、授权与发布状态可继续使用。 */
    public void changeAvailability(AvailabilityStatus availability) {
        availabilityStatus = Objects.requireNonNull(availability, "业务可用状态");
    }

    /** 改号时保留旧路径，历史别名与编号变更一起提交。 */
    public void rename(String newCode) {
        CatalogPath.displayCode(newCode);
        if (!displayCode.equals(newCode)) {
            Set<ListingCodeAlias> updated = new HashSet<>(aliases);
            updated.add(new ListingCodeAlias(cityCode, displayCode));
            updated.remove(new ListingCodeAlias(cityCode, newCode));
            aliases = Set.copyOf(updated);
            displayCode = newCode;
            requireNewReview();
        }
    }

    /**
     * 导入同城历史编号以兼容旧链接。旧路径的父路由独立，允许曾用编号与现代筛选入口同名。
     * @throws IllegalArgumentException 旧编号无法作为独立路径段
     */
    public void rememberLegacyCode(String code) {
        ListingCodeAlias alias = new ListingCodeAlias(cityCode, code);
        if (!displayCode.equals(code) && !aliases.contains(alias)) {
            Set<ListingCodeAlias> updated = new HashSet<>(aliases);
            updated.add(alias);
            aliases = Set.copyOf(updated);
        }
    }

    /** 修改地区或公开资料会使原核验失效，即使已知年龄仍满足下限。 */
    public void reviseProfile(DistrictId newDistrict, ListingProfile newProfile) {
        Objects.requireNonNull(newDistrict, "行政区");
        Objects.requireNonNull(newProfile, "公开资料");
        district = newDistrict;
        profile = newProfile;
        requireNewReview();
    }

    /** 整体替换档位并派生起步价，确保列表排序与详情报价使用同一份快照。 */
    public void replaceOffers(Set<ListingOffer> newOffers) {
        offers = Set.copyOf(newOffers);
        minPriceAmount = offers.stream()
                .filter(ListingOffer::pricedInYuan)
                .map(ListingOffer::priceAmount)
                .min(Integer::compareTo)
                .orElse(null);
        requireNewReview();
    }

    /** 新联络入口需要一并接受公开授权审核。 */
    public void replaceContacts(Set<ListingContact> newContacts) {
        contacts = Set.copyOf(newContacts);
        requireNewReview();
    }

    /** 媒体变更可能改变被摄主体及公开授权，需对新版本重新审核。 */
    public void replaceMedia(Set<ListingMedia> newMedia) {
        media = Set.copyOf(newMedia);
        requireNewReview();
    }

    /** 新标签亦描述档案主体，更改后重新审核整份公开投影。 */
    public void replaceTags(Set<UUID> tagIds) {
        tags = tagIds.stream().map(id -> new ListingTag(AggregateReference.to(id)))
                .collect(Collectors.toUnmodifiableSet());
        requireNewReview();
    }

    /**
     * 在调用方完成地区、对象级审核授权后记录本版资料的人工结论。
     * @throws ForbiddenException 主体没有审核角色
     * @throws ConflictException 缺少三项确认、档案年龄未知或已公开
     */
    public void verifyCompliance(CurrentUser reviewer, ReviewFindings findings, Instant verifiedAt) {
        if (!reviewer.hasAnyRole(ActorRole.REVIEWER, ActorRole.ADMIN)) {
            throw new ForbiddenException("当前主体无权核验档案");
        }
        if (profile.age() == null || !findings.approved() || publishStatus == PublishStatus.PUBLISHED) {
            throw new ConflictException("本版档案未满足重新核验或通过审核的条件");
        }
        complianceVerifiedAt = Objects.requireNonNull(verifiedAt, "核验时间");
        complianceVerifiedBy = Objects.requireNonNull(reviewer.principalId(), "审核人");
        complianceStatus = ComplianceStatus.VERIFIED;
    }

    /**
     * 首次发布或恢复公开时记录发布时间，重复发布保留原排序位置。
     * @throws ConflictException 当前版本没有有效审核结论，或发布时间早于核验时间
     */
    public void publish(Instant at) {
        Objects.requireNonNull(at, "发布时间");
        if (complianceStatus != ComplianceStatus.VERIFIED || complianceVerifiedBy == null
                || complianceVerifiedBy.isBlank() || complianceVerifiedAt == null || at.isBefore(complianceVerifiedAt)) {
            throw new ConflictException("公开发布需要有效的成年主体与授权核验结论");
        }
        if (publishStatus != PublishStatus.PUBLISHED) {
            publishedAt = at;
            publishStatus = PublishStatus.PUBLISHED;
        }
    }

    /** 撤销授权后即刻退出公开范围，同一次版本写入保留原核验人的审计线索。 */
    public void revokeCompliance() {
        publishStatus = PublishStatus.UNPUBLISHED;
        complianceStatus = ComplianceStatus.REVOKED;
    }

    /** 主动下架时保留当前资料的核验结论，以支持重新发布。 */
    public void unpublish() {
        publishStatus = PublishStatus.UNPUBLISHED;
    }

    private void requireNewReview() {
        if (publishStatus == PublishStatus.PUBLISHED) {
            unpublish();
        }
        complianceStatus = ComplianceStatus.PENDING;
        complianceVerifiedAt = null;
        complianceVerifiedBy = null;
    }
}
