package com.studentunion.catalog.application.admin.collection;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.collection.ListingCollection;
import com.studentunion.catalog.domain.collection.ListingCollectionRepository;
import com.studentunion.catalog.infrastructure.admin.AdminCollectionReader;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.order.OrderAllocation;
import com.studentunion.shared.order.OrderBatch;
import com.studentunion.shared.order.OrderItem;

/** 专区资料、规则及发布状态由同一带版本聚合保存，写操作与运营审计共同提交。 */
@Service
@Transactional
public class CollectionAdministration {
    private final ListingCollectionRepository collections;
    private final AdminCollectionReader reader;
    private final RegionQueryPort regions;
    private final AdminAuditRecorder audit;
    private final OrderAllocation orders;

    CollectionAdministration(ListingCollectionRepository collections, AdminCollectionReader reader,
            RegionQueryPort regions,
            AdminAuditRecorder audit, OrderAllocation orders) {
        this.collections = collections;
        this.reader = reader;
        this.regions = regions;
        this.audit = audit;
        this.orders = orders;
    }

    /** 从同一快照中读取符合显式城市、状态条件的总数与结果页。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<AdminCollectionRow> list(@Nullable CityCode city, @Nullable PublishStatus status,
            PageQuery page) {
        return reader.list(city, status, page);
    }

    /** 在同一快照中返回完整卡片与两类成员规则。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminCollectionDetail detail(UUID id) {
        return reader.detail(id);
    }

    /** 在已启用城市创建专区草稿，写入前核对选入档案的真实归属。 */
    public AdminCollectionDetail create(CollectionRevision edit, @Nullable Long expectedVersion, CurrentUser actor) {
        AggregateVersions.requireNew(expectedVersion);
        regions.requireEnabledCity(edit.city());
        int order = orders.resolve(edit.sortOrder(), "catalog:collections:" + edit.city().value(),
                () -> collections.maxOrder(edit.city()));
        var collection = new ListingCollection(UUID.randomUUID(), edit.city(), edit.slug(), edit.title(),
                edit.description(),
                edit.coverUrl(), edit.ruleMode(), order);
        replaceRules(collection, edit);
        return save(collection, actor, CatalogAudit.COLLECTION_CREATED);
    }

    /** 一次替换卡片、标签条件和手工选入项，校验显式城市与原专区一致。 */
    public AdminCollectionDetail update(UUID id, long version, CollectionRevision edit, CurrentUser actor) {
        ListingCollection collection = requireVersion(id, version, edit.city());
        collection.changeSlug(edit.slug());
        collection.configure(edit.title(), edit.description(), edit.coverUrl(), edit.sortOrder());
        replaceRules(collection, edit);
        return save(collection, actor, CatalogAudit.COLLECTION_UPDATED);
    }

    /** 发布专区或撤下入口，C 端查询仍逐条检查成员档案的公开资格。 */
    public AdminCollectionDetail setPublished(UUID id, long version, boolean published, @Nullable String cityCode,
            CurrentUser actor) {
        ListingCollection collection = requireVersion(id, version, cityCode == null ? null : new CityCode(cityCode));
        if (published) {
            collection.publish();
        } else {
            collection.unpublish();
        }
        return save(collection, actor,
                published ? CatalogAudit.COLLECTION_PUBLISHED : CatalogAudit.COLLECTION_UNPUBLISHED);
    }

    /** 批量调整同城专区的入口位置，返回本批专区按新序号和稳定标识排列的卡片。 */
    public List<AdminCollectionRow> reorder(CityCode city, List<OrderItem> items, CurrentUser actor) {
        OrderBatch.apply(items, id -> collections.findById(id).filter(collection -> city.equals(collection.cityCode()))
                .orElseThrow(() -> new ResourceNotFoundException("指定城市没有该专区")),
                ListingCollection::reorder, collections::save);
        audit.record(actor, CatalogAudit.COLLECTIONS_REORDERED, city.value(), city, null,
                OrderBatch.auditDetails(items));
        return reader.reordered(city, items.stream().map(OrderItem::id).toList());
    }

    /** 删除指定版本的草稿或下架专区，规则及手工选入与审计随根行一并提交。 */
    public void delete(UUID id, long version, @Nullable CityCode city, String reason, CurrentUser actor) {
        ListingCollection collection = collections.findForDeletionById(id)
                .orElseThrow(() -> new ResourceNotFoundException("专区不存在"));
        requireVersion(collection, version, city);
        collection.publishStatus().requireDeletable("专区");
        collections.delete(collection);
        audit.record(actor, CatalogAudit.COLLECTION_DELETED, id.toString(), collection.cityCode(),
                reason,
                Map.of("version", version, "slug", collection.slug(), "publishStatus", collection.publishStatus()));
    }

    private void replaceRules(ListingCollection collection, CollectionRevision edit) {
        reader.requireReferences(edit);
        collection.replaceRules(edit.ruleMode(), edit.tagIds(), edit.manualListings());
    }

    private ListingCollection requireVersion(UUID id, long version, @Nullable CityCode city) {
        ListingCollection collection = collections.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("专区不存在"));
        requireVersion(collection, version, city);
        return collection;
    }

    private static void requireVersion(ListingCollection collection, long version, @Nullable CityCode city) {
        if (city != null && !city.equals(collection.cityCode())) {
            throw new ResourceNotFoundException("指定城市没有该专区");
        }
        AggregateVersions.require(collection, version);
    }

    private AdminCollectionDetail save(ListingCollection collection, CurrentUser actor, AuditAction action) {
        ListingCollection saved = collections.save(collection);
        audit.record(actor, action, saved.id().toString(), saved.cityCode(), null,
                Map.of("version", Objects.requireNonNull(saved.version())));
        return reader.detail(saved.id());
    }
}
