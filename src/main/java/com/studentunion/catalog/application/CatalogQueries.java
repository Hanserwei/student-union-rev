package com.studentunion.catalog.application;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.PublishedListingCardSummary;
import com.studentunion.catalog.PublishedListingRef;
import com.studentunion.catalog.application.browse.ListingCardResponse;
import com.studentunion.catalog.application.browse.ListingFilter;
import com.studentunion.catalog.application.browse.ListingFiltersResponse;
import com.studentunion.catalog.application.browse.ListingSearchResponse;
import com.studentunion.catalog.application.browse.ListingSuggestion;
import com.studentunion.catalog.application.collection.CollectionCard;
import com.studentunion.catalog.application.collection.CollectionDetail;
import com.studentunion.catalog.application.detail.LegacyListingResponse;
import com.studentunion.catalog.application.detail.ListingDetailResponse;
import com.studentunion.catalog.application.detail.MemberMediaDescriptor;
import com.studentunion.catalog.infrastructure.CatalogTags;
import com.studentunion.catalog.infrastructure.CollectionReader;
import com.studentunion.catalog.infrastructure.ListingCards;
import com.studentunion.catalog.infrastructure.ListingDetails;
import com.studentunion.catalog.infrastructure.ListingKeyword;
import com.studentunion.catalog.infrastructure.VisibleListings;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ResourceNotFoundException;

/**
 * 城市启用状态、档案可见性、匹配总数和媒体访问范围必须来自同一数据库快照。
 * 通过地区端口读取地名，已停用行政区仍可解释历史档案。
 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class CatalogQueries implements PublicListingLookup {

    private final RegionQueryPort regions;
    private final ListingCards cards;
    private final CatalogTags tags;
    private final ListingDetails details;
    private final CollectionReader collections;

    CatalogQueries(RegionQueryPort regions, ListingCards cards, CatalogTags tags, ListingDetails details,
            CollectionReader collections) {
        this.regions = regions;
        this.cards = cards;
        this.tags = tags;
        this.details = details;
        this.collections = collections;
    }

    /**
     * 车库筛选作用于已发布、已核验的档案，非本城或已停用行政区统一拒绝。
     * @throws BusinessException 指定的行政区无效，对应 HTTP 400
     */
    public PageResult<ListingCardResponse> listings(CityCode city, ListingFilter filter, PageQuery page) {
        if (filter.districtId() != null) {
            regions.requireEnabledDistrict(city, filter.districtId());
        }
        return cards.garage(scope(city), filter, page);
    }

    /** 只列出当前可选行政区和启用的标签。 */
    public ListingFiltersResponse filters(CityCode city) {
        return tags.filters(regions.enabledDistricts(city));
    }

    /**
     * 取同一关键词匹配顺序下的前十条公开候选。
     * @throws BusinessException 去除首尾空白后关键词长度不在 1 至 80 个码点内
     */
    public List<ListingSuggestion> suggest(CityCode city, String query) {
        return cards.suggest(scope(city), new ListingKeyword(query));
    }

    /**
     * 返回规范化后的关键词和完整匹配集的分页。
     * @throws BusinessException 去除首尾空白后关键词长度不在 1 至 80 个码点内
     */
    public ListingSearchResponse search(CityCode city, String query, PageQuery page) {
        VisibleListings scope = scope(city);
        ListingKeyword keyword = new ListingKeyword(query);
        return new ListingSearchResponse(keyword.value(), cards.search(scope, keyword, page));
    }

    /**
     * 通过当前编号读取公开档案。
     * @throws ResourceNotFoundException 城市未启用或档案不可见
     */
    public ListingDetailResponse detail(CityCode city, String code) {
        return details.detail(scope(city), code);
    }

    /**
     * 旧链接使用路径指定的城市解析编号和别名，同时验证请求来源城市仍已启用。
     * @throws ResourceNotFoundException 任一城市未启用或编号不可见
     */
    public LegacyListingResponse legacy(CityCode context, CityCode target, String code) {
        if (!context.equals(target)) {
            regions.requireEnabledCity(context);
        }
        VisibleListings scope = scope(target);
        String canonical = details.resolveLegacy(target.value(), code);
        return new LegacyListingResponse(target.value(), canonical, details.detail(scope, canonical));
    }

    /**
     * 会员请求读取公开档案下的实拍；认证由受保护路由在调用前完成。
     * @throws ResourceNotFoundException 城市未启用或档案不可见
     */
    public List<MemberMediaDescriptor> realShots(CityCode city, String code) {
        regions.requireEnabledCity(city);
        return details.realShots(city, code);
    }

    /**
     * 在交付字节前重新核验地区、档案及访问级别。
     * @throws ResourceNotFoundException 地区未开放、档案被撤下或媒体不在会员图集内
     */
    public MemberMediaDescriptor requireMemberMedia(CityCode city, String code, UUID mediaId) {
        regions.requireEnabledCity(city);
        return details.requireRealShot(city, code, mediaId);
    }

    /** 返回当前已启用城市发布的所有专区及各自的可见档案数。 */
    public List<CollectionCard> collections(CityCode city) {
        regions.requireEnabledCity(city);
        return collections.collections(city.value());
    }

    /**
     * 查询专题说明和去重后的公开档案列表。
     * @throws ResourceNotFoundException 当前城市未启用或专区未发布
     */
    public CollectionDetail collection(CityCode city, String slug, PageQuery page) {
        return collections.collection(scope(city), slug, page);
    }

    /** {@inheritDoc} */
    @Override
    public PublishedListingRef requirePublished(CityCode city, String displayCode) {
        regions.requireEnabledCity(city);
        return details.reference(city, displayCode);
    }

    /** {@inheritDoc} */
    @Override
    public Optional<PublishedListingRef> findPublishedById(UUID listingId) {
        return Optional.ofNullable(findPublishedCardsByIds(List.of(listingId)).get(listingId))
                .map(card -> new PublishedListingRef(card.listingId(), new CityCode(card.cityCode()),
                        card.displayCode(), card.stageName(), card.availabilityStatus()));
    }

    /** {@inheritDoc} */
    @Override
    public Map<UUID, PublishedListingCardSummary> findPublishedCardsByIds(Collection<UUID> listingIds) {
        return cards.publishedByIds(listingIds, regions);
    }

    private VisibleListings scope(CityCode city) {
        return new VisibleListings(city, regions.districtNames(city));
    }
}
