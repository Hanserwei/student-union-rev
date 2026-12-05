package com.studentunion.catalog.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.PublishedListingCardSummary;
import com.studentunion.catalog.PublishedListingTag;
import com.studentunion.catalog.application.browse.ListingCardResponse;
import com.studentunion.catalog.application.browse.ListingFilter;
import com.studentunion.catalog.application.browse.ListingSuggestion;
import com.studentunion.catalog.application.browse.TagSummary;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

/** 车库、搜索与专区共用的卡片读取器。封面和标签不会放大分页的基数。 */
@Repository
public class ListingCards {

    private static final String COLUMNS = """
            SELECT l.id, l.city_code, l.display_code, l.stage_name, l.district_id, l.landmark, l.min_price_amount,
                   l.availability_status, l.verified_badge, l.published_at,
                   (SELECT coalesce(m.thumbnail_url, m.url) FROM listing_media m
                    WHERE m.listing_id = l.id AND m.access_level = 'PUBLIC'
                      AND (m.media_type = 'IMAGE' OR m.thumbnail_url IS NOT NULL)
                    ORDER BY m.sort_order, m.id LIMIT 1) AS cover
            """;

    private final JdbcClient jdbc;
    private final CatalogTags tags;

    ListingCards(JdbcClient jdbc, CatalogTags tags) {
        this.jdbc = jdbc;
        this.tags = tags;
    }

    /** 批量读取档案、地名及标签，查询次数与当前页覆盖的城市数无关。 */
    public Map<UUID, PublishedListingCardSummary> publishedByIds(Collection<UUID> listingIds, RegionQueryPort regions) {
        if (listingIds.isEmpty()) {
            return Map.of();
        }
        List<CardRow> rows = jdbc.sql(COLUMNS + " FROM listing l WHERE " + VisibleListings.PUBLISHED
                        + " AND l.id = ANY(:ids)")
                .param("ids", listingIds.toArray(UUID[]::new)).query((rs, n) -> CardRow.read(rs)).list();
        Map<UUID, String> districts = regions.districtNamesInEnabledCities(
                rows.stream().map(CardRow::districtId).distinct().toList());

        Map<UUID, PublishedListingCardSummary> visible = new HashMap<>();
        Map<UUID, List<PublishedListingTag>> labels = tags.publicLabels(rows.stream().map(CardRow::id).toList());
        for (CardRow row : rows) {
            String district = districts.get(row.districtId());
            if (district != null) {
                visible.put(row.id(), row.summary(district, labels.getOrDefault(row.id(), List.of())));
            }
        }
        return Map.copyOf(visible);
    }

    /** 返回符合所有筛选条件的公开卡片和精确命中总数。 */
    public PageResult<ListingCardResponse> garage(VisibleListings scope, ListingFilter filter, PageQuery page) {
        return page(scope, CatalogSelection.garage(filter), page);
    }

    /** 关键词命中时以精确编号和前缀优先，余项按发布时间及稳定标识倒序。 */
    public PageResult<ListingCardResponse> search(VisibleListings scope, ListingKeyword keyword, PageQuery page) {
        return page(scope, keyword.selection(scope), page);
    }

    /** 按完整搜索的相同顺序返回前十项，候选不读取费用、媒体或联系方式。 */
    public List<ListingSuggestion> suggest(VisibleListings scope, ListingKeyword keyword) {
        CatalogSelection selection = keyword.selection(scope);
        String sql = "SELECT l.display_code, l.stage_name, l.district_id, l.landmark, l.availability_status "
                + VisibleListings.FROM + selection.predicate() + " ORDER BY " + selection.order() + " LIMIT 10";
        return jdbc.sql(sql).params(selection.parameters()).param("city", scope.city())
                .query((rs, row) -> new ListingSuggestion(rs.getString("display_code"), rs.getString("stage_name"),
                        scope.district(rs.getObject("district_id", UUID.class)).name(), rs.getString("landmark"),
                        AvailabilityStatus.valueOf(rs.getString("availability_status")))).list();
    }

    PageResult<ListingCardResponse> page(VisibleListings scope, CatalogSelection selection, PageQuery page) {
        String from = VisibleListings.FROM + selection.predicate();
        long count = jdbc.sql("SELECT count(*) " + from).params(selection.parameters()).param("city", scope.city())
                .query(Long.class).single();
        if (count <= page.offset()) {
            return new PageResult<>(List.of(), page, count);
        }
        List<CardRow> rows = jdbc.sql(COLUMNS + from + " ORDER BY " + selection.order() + " LIMIT :size OFFSET :offset")
                .params(selection.parameters()).param("city", scope.city()).param("size", page.size())
                .param("offset", page.offset()).query((rs, row) -> CardRow.read(rs)).list();
        Map<UUID, List<TagSummary>> pageTags = tags.forListings(scope.city(), rows.stream().map(CardRow::id).toList());
        List<ListingCardResponse> cards = rows.stream()
                .map(row -> row.withTags(scope.district(row.districtId()).name(), pageTags.getOrDefault(row.id(), List.of())))
                .toList();
        return new PageResult<>(cards, page, count);
    }

    /**
     * 标签在当前页选定之后批量读取，这份中间行只存在于组装分页的过程中。
     *
     * @param id 档案的稳定标识，展示编号变更后仍指向同一档案
     * @param city 查询命中的档案归属城市，用于批量取得当前卡片的标签和地名
     * @param code 档案在所属城市当前使用的展示编号，用于生成详情路径
     * @param name 档案对外展示的花名
     * @param cover 按公开媒体顺序选择的封面地址，没有可用封面时为空
     * @param price 人民币档位的最低报价（整元），没有人民币档位时为空
     * @param districtId 档案所在行政区的标识，须与档案归属同城
     * @param landmark 供访客辨认位置的公开地标文案
     * @param status 档案的营业状态，与发布和合规核验分别维护
     * @param badge 当前公开资料是否展示认证徽标，人工合规核验另行记录
     * @param publishedAt 档案最近一次进入公开状态的 UTC 时刻
     */
    private record CardRow(
            UUID id,
            String city,
            String code,
            String name,
            @Nullable String cover,
            @Nullable Integer price,
            UUID districtId,
            String landmark,
            AvailabilityStatus status,
            boolean badge,
            Instant publishedAt) {

        static CardRow read(ResultSet rs) throws SQLException {
            return new CardRow(rs.getObject("id", UUID.class), rs.getString("city_code"), rs.getString("display_code"),
                    rs.getString("stage_name"), rs.getString("cover"), rs.getObject("min_price_amount", Integer.class),
                    rs.getObject("district_id", UUID.class), rs.getString("landmark"),
                    AvailabilityStatus.valueOf(rs.getString("availability_status")), rs.getBoolean("verified_badge"),
                    rs.getTimestamp("published_at").toInstant());
        }

        PublishedListingCardSummary summary(String district, List<PublishedListingTag> labels) {
            return new PublishedListingCardSummary(id, city, code, name, district, landmark, cover, price, status, badge, labels);
        }

        ListingCardResponse withTags(String district, List<TagSummary> tags) {
            return new ListingCardResponse(id, code, name, cover, price, district, landmark, status, badge,
                    List.copyOf(tags), publishedAt);
        }
    }
}
