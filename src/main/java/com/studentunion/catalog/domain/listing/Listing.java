package com.studentunion.catalog.domain.listing;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.ListingPendingReviewEvent;
import com.studentunion.catalog.domain.CatalogPath;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.profile.ListingContact;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.ListingOffer;
import com.studentunion.catalog.domain.profile.ListingProfile;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.EventfulAggregate;

/** 人物档案是资料、报价、联系方式、媒体及审核结论的并发边界。公开资料变更后必须重新核验。 */
@Table("listing")
public final class Listing extends EventfulAggregate {

    /** 同次原子删除可解除关联的会员实拍数量上限。 */
    public static final int MAX_REAL_SHOT_DELETIONS = 50;

    @Id
    private final UUID id;
    private final CityCode cityCode;
    private String displayCode;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    private DistrictId district;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    private ListingProfile profile;

    private AvailabilityStatus availabilityStatus = AvailabilityStatus.RESTING;
    private PublishStatus publishStatus = PublishStatus.DRAFT;
    private ComplianceStatus complianceStatus = ComplianceStatus.PENDING;
    private @Nullable Instant complianceVerifiedAt;
    private @Nullable String complianceVerifiedBy;
    private @Nullable Instant publishedAt;
    private @Nullable Integer minPriceAmount;

    @MappedCollection(idColumn = "listing_id")
    private Set<ListingOffer> offers = Set.of();
    @MappedCollection(idColumn = "listing_id")
    private Set<ListingContact> contacts = Set.of();
    @MappedCollection(idColumn = "listing_id")
    private Set<ListingMedia> media = Set.of();
    @MappedCollection(idColumn = "listing_id")
    private Set<ListingTag> tags = Set.of();
    @MappedCollection(idColumn = "listing_id")
    private Set<ListingCodeAlias> aliases = Set.of();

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

    /** 首次入队或从已核验、已撤销重新入队时，记录本次修订后的编号与花名。 */
    public void recordReviewTransition(@Nullable ComplianceStatus previous, Instant now) {
        if (previous != ComplianceStatus.PENDING && complianceStatus == ComplianceStatus.PENDING) {
            registerEvent(new ListingPendingReviewEvent(UUID.randomUUID(), id, cityCode, displayCode,
                    profile.stageName(), now));
        }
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
        rememberLegacyCodes(List.of(code));
    }

    /**
     * 整批校验成功才替换旧路径集合，忽略当前编号和重复别名。资料包可一次合并大量历史路径。
     * @throws IllegalArgumentException 任一编号不是合法路径段，原集合保持不变
     */
    public void rememberLegacyCodes(Collection<String> codes) {
        Set<ListingCodeAlias> updated = new HashSet<>(aliases);
        for (String code : codes) {
            if (!displayCode.equals(code)) {
                updated.add(new ListingCodeAlias(cityCode, code));
            }
        }
        if (updated.size() != aliases.size()) {
            aliases = Set.copyOf(updated);
        }
    }

    /** 原核验仅对送审版本有效，修改地区或公开资料后须重新审核。 */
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
     * @throws ConflictException 未确认内容合法或发布授权，或档案已公开
     */
    public void verifyCompliance(CurrentUser reviewer, ReviewFindings findings, Instant verifiedAt) {
        if (!reviewer.hasAnyRole(ActorRole.REVIEWER, ActorRole.ADMIN)) {
            throw new ForbiddenException("当前主体无权核验档案");
        }
        if (!findings.approved() || publishStatus == PublishStatus.PUBLISHED) {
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
                || complianceVerifiedBy.isBlank() || complianceVerifiedAt == null
                || at.isBefore(complianceVerifiedAt)) {
            throw new ConflictException("公开发布需要有效的内容合规与发布授权核验结论");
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

    /** 运营整包提交只覆盖公开封面，私有实拍有独立的文件生命周期。 */
    public void replacePublicMedia(Set<ListingMedia> publicMedia) {
        if (publicMedia.stream().anyMatch(item -> item.accessLevel() != AccessLevel.PUBLIC)) {
            throw new IllegalArgumentException("公开媒体集合仅接受公开封面");
        }
        Set<ListingMedia> updated = new HashSet<>(publicMedia);
        media.stream().filter(item -> item.accessLevel() == AccessLevel.MEMBER_ONLY).forEach(updated::add);
        replaceMedia(updated);
    }

    /** 新素材必须重新核验被摄主体和授权。 */
    public void addMemberMedia(ListingMedia item) {
        if (item.accessLevel() != AccessLevel.MEMBER_ONLY || media.stream().anyMatch(m -> m.id().equals(item.id()))) {
            throw new IllegalArgumentException("需要独立的会员素材标识");
        }
        Set<ListingMedia> updated = new HashSet<>(media);
        updated.add(item);
        replaceMedia(updated);
    }

    /**
     * 仅重新编号现有会员实拍。完整核对标识后一次替换集合，原件、缩略图及人工核验结论继续有效。
     * @throws BusinessException 顺序为空、重复或遗漏了本档案的实拍
     * @throws ResourceNotFoundException 标识未指向本档案的会员实拍
     */
    public void reorderMemberMedia(List<UUID> orderedMediaIds) {
        Set<UUID> requested = new HashSet<>(orderedMediaIds);
        if (requested.isEmpty() || requested.size() != orderedMediaIds.size()) {
            throw new BusinessException("实拍排序须是非空且无重复的完整列表");
        }
        Map<UUID, ListingMedia> members = media.stream().filter(item -> item.accessLevel() == AccessLevel.MEMBER_ONLY)
                .collect(Collectors.toMap(ListingMedia::id, Function.identity()));
        if (!members.keySet().containsAll(requested)) {
            throw new ResourceNotFoundException("档案中没有指定的会员实拍");
        }
        if (members.size() != requested.size()) {
            throw new BusinessException("排序须包含本档案的全部会员实拍");
        }

        Set<ListingMedia> updated = new HashSet<>();
        media.stream().filter(item -> item.accessLevel() == AccessLevel.PUBLIC).forEach(updated::add);
        for (int index = 0; index < orderedMediaIds.size(); index++) {
            updated.add(members.get(orderedMediaIds.get(index)).withSortOrder(index));
        }
        media = Set.copyOf(updated);
    }

    /** 移除本档案拥有的会员实拍，公开封面和其他档案的媒体均按不存在处理。 */
    public void removeMemberMedia(UUID mediaId) {
        removeMemberMedia(List.of(mediaId));
    }

    /**
     * 完整核对归属后一次替换媒体集合，并使本版核验失效。
     * @throws BusinessException 标识为空、重复或超过单批上限
     * @throws ResourceNotFoundException 任一标识并非本档案的会员实拍
     */
    public void removeMemberMedia(List<UUID> mediaIds) {
        if (mediaIds.isEmpty() || mediaIds.size() > MAX_REAL_SHOT_DELETIONS) {
            throw new BusinessException("每次须删除 1 至 " + MAX_REAL_SHOT_DELETIONS + " 项会员实拍");
        }
        Set<UUID> requested = new HashSet<>(mediaIds);
        if (requested.contains(null) || requested.size() != mediaIds.size()) {
            throw new BusinessException("实拍标识不能为空或重复");
        }
        Set<ListingMedia> updated = new HashSet<>(media);
        updated.removeIf(item -> item.accessLevel() == AccessLevel.MEMBER_ONLY && requested.contains(item.id()));
        if (media.size() - updated.size() != requested.size()) {
            throw new ResourceNotFoundException("档案实拍不存在");
        }
        replaceMedia(updated);
    }

    /** 删除旧链接映射；当前编号不属于别名集合。 */
    public void forgetLegacyCode(String code) {
        Set<ListingCodeAlias> updated = new HashSet<>(aliases);
        if (!updated.remove(new ListingCodeAlias(cityCode, code))) {
            throw new ResourceNotFoundException("历史编号不存在");
        }
        aliases = Set.copyOf(updated);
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

    /** 对象级授权和操作审计使用聚合本身的城市。 */
    public CityCode cityCode() {
        return cityCode;
    }

    /** 返回当前对外使用的编号。 */
    public String displayCode() {
        return displayCode;
    }

    /** 返回当前资料所属行政区。 */
    public UUID districtId() {
        return district.value();
    }

    /** 返回本版资料的不可变快照。 */
    public ListingProfile profile() {
        return profile;
    }

    /** 营业状态独立于审核与发布。 */
    public AvailabilityStatus availabilityStatus() {
        return availabilityStatus;
    }

    /** 返回最近一次有效或已撤销核验的时间。 */
    public @Nullable Instant complianceVerifiedAt() {
        return complianceVerifiedAt;
    }

    /** 核验人仅供后台工作台显示。 */
    public @Nullable String complianceVerifiedBy() {
        return complianceVerifiedBy;
    }

    /** 返回最后一次进入公开状态的时间。 */
    public @Nullable Instant publishedAt() {
        return publishedAt;
    }

    /** 报价快照不可通过集合引用修改。 */
    public Set<ListingOffer> offers() {
        return Set.copyOf(offers);
    }

    /** 后台读取已提交审核的联系入口。 */
    public Set<ListingContact> contacts() {
        return Set.copyOf(contacts);
    }

    /** 区分访问级别后交付对应媒体投影。 */
    public Set<ListingMedia> media() {
        return Set.copyOf(media);
    }

    /** 仅暴露关联字典标识。 */
    public Set<UUID> tagIds() {
        return tags.stream().map(tag -> tag.tagId().getId()).collect(Collectors.toUnmodifiableSet());
    }

    /** 仅返回本档案的历史别名。 */
    public Set<String> aliasCodes() {
        return aliases.stream().map(ListingCodeAlias::aliasCode).collect(Collectors.toUnmodifiableSet());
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
