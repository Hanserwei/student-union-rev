package com.studentunion.catalog.domain.collection;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.CatalogPath;
import com.studentunion.catalog.domain.CatalogValues;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 城市专题保存入口资料、规则标签和手工选入项。读取成员时仍须逐条检查档案的公开资格。 */
@Table("collection")
public final class ListingCollection extends AuditedAggregate {

    @Id
    private final UUID id;
    private final CityCode cityCode;
    private String slug;
    private String title;
    private String description;
    private @Nullable String coverUrl;
    private RuleMode ruleMode;
    private int sortOrder;
    private PublishStatus publishStatus = PublishStatus.DRAFT;

    @MappedCollection(idColumn = "collection_id")
    private Set<CollectionTag> tags = Set.of();
    @MappedCollection(idColumn = "collection_id")
    private Set<CollectionListing> selections = Set.of();

    /** 创建或恢复本市专题，初始为草稿。 */
    public ListingCollection(UUID id, CityCode cityCode, String slug, String title, String description,
            @Nullable String coverUrl, RuleMode ruleMode, int sortOrder) {
        this.id = Objects.requireNonNull(id, "专区标识");
        this.cityCode = Objects.requireNonNull(cityCode, "城市");
        this.slug = CatalogPath.segment(slug);
        this.ruleMode = Objects.requireNonNull(ruleMode, "匹配方式");
        configure(title, description, coverUrl, sortOrder);
    }

    /** 全站唯一标识供审计和后台定位使用。 */
    public UUID id() {
        return id;
    }

    /** 专区创建后归属固定，手工选入关系使用同城复合外键。 */
    public CityCode cityCode() {
        return cityCode;
    }

    /** 同一城市内调整公开入口路径，由数据库唯一键裁决并发冲突。 */
    public void changeSlug(String slug) {
        this.slug = CatalogPath.segment(slug);
    }

    /** 维护专区入口卡片。封面可空，前端据此展示无图入口。 */
    public void configure(String title, String description, @Nullable String coverUrl, @Nullable Integer sortOrder) {
        CatalogValues.required(title, "标题");
        Objects.requireNonNull(description, "专区说明");
        String safeCover = PublicMediaUrl.optional(coverUrl);
        if (sortOrder != null) {
            reorder(sortOrder);
        }
        this.title = title;
        this.description = description;
        this.coverUrl = safeCover;
    }

    /** 原子替换两类成员来源，防止切换匹配方式时读到旧的手工顺序或标签。 */
    public void replaceRules(RuleMode mode, Set<UUID> tagIds, Map<UUID, Integer> listingOrder) {
        Objects.requireNonNull(mode, "匹配方式");
        Set<CollectionTag> updatedTags = tagIds.stream().map(id -> new CollectionTag(AggregateReference.to(id)))
                .collect(Collectors.toUnmodifiableSet());
        Set<CollectionListing> updatedSelections = listingOrder.entrySet().stream()
                .map(item -> new CollectionListing(cityCode, AggregateReference.to(item.getKey()), item.getValue()))
                .collect(Collectors.toUnmodifiableSet());
        ruleMode = mode;
        tags = updatedTags;
        selections = updatedSelections;
    }

    /** 允许公开读取当前城市的专区入口。 */
    public void publish() {
        publishStatus = PublishStatus.PUBLISHED;
    }

    /** 同时撤下专区入口与详情。 */
    public void unpublish() {
        publishStatus = PublishStatus.UNPUBLISHED;
    }

    /** 删除审计保留专区在该城市的公开路径。 */
    public String slug() {
        return slug;
    }

    /** 运营决策依据的当前发布状态。 */
    public PublishStatus publishStatus() {
        return publishStatus;
    }

    /** 调整同城入口的展示位置，保留发布状态与选入规则。 */
    public void reorder(int sortOrder) {
        this.sortOrder = CatalogValues.order(sortOrder);
    }
}
