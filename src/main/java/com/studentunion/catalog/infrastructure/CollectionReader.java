package com.studentunion.catalog.infrastructure;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.catalog.application.browse.ListingCardResponse;
import com.studentunion.catalog.application.collection.CollectionCard;
import com.studentunion.catalog.application.collection.CollectionDetail;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 专区规则与人工选入按存在性判断并集，重复命中的档案只计数和展示一次。 */
@Repository
public class CollectionReader {

    // 空规则专区不自动纳入全城。配置中的每个规则标签都须有效且命中。
    private static final String MATCH = """
             AND ((c.rule_mode IN ('MANUAL', 'HYBRID') AND EXISTS
                   (SELECT 1 FROM collection_listing cl WHERE cl.collection_id = c.id AND cl.listing_id = l.id))
               OR (c.rule_mode IN ('TAG_RULE', 'HYBRID')
                   AND EXISTS (SELECT 1 FROM collection_tag ct WHERE ct.collection_id = c.id)
                   AND NOT EXISTS (SELECT 1 FROM collection_tag ct WHERE ct.collection_id = c.id
                       AND NOT EXISTS (SELECT 1 FROM listing_tag lt JOIN tag t ON t.id = lt.tag_id
                           JOIN tag_group g ON g.id = t.group_id WHERE lt.listing_id = l.id
                             AND lt.tag_id = ct.tag_id AND t.enabled AND g.enabled))))
            """;
    private static final String COLLECTION = """
            FROM collection c WHERE c.city_code = :city AND c.publish_status = 'PUBLISHED'
            """;
    private static final String METADATA = "SELECT c.slug, c.title, c.description, c.cover_url, c.sort_order,"
            + " (SELECT count(*) " + VisibleListings.FROM + MATCH + ") AS matching_count " + COLLECTION;

    private final JdbcClient jdbc;
    private final ListingCards cards;

    CollectionReader(JdbcClient jdbc, ListingCards cards) {
        this.jdbc = jdbc;
        this.cards = cards;
    }

    /** 返回全部已发布的专区，空专区仍作为入口返回。 */
    public List<CollectionCard> collections(String city) {
        return jdbc.sql(METADATA + " ORDER BY c.sort_order, c.id").param("city", city)
                .query(CollectionCard.class).list();
    }

    /** 专区只从当前城市解析；手工置入档案先按编辑排序，其他匹配按时间排序。 */
    public CollectionDetail collection(VisibleListings scope, String slug, PageQuery page) {
        CollectionCard metadata = jdbc.sql(METADATA + " AND c.slug = :slug").param("city", scope.city())
                .param("slug", slug).query(CollectionCard.class).optional()
                .orElseThrow(() -> new ResourceNotFoundException("当前城市中无此公开专区"));
        String predicate = " AND EXISTS (SELECT 1 " + COLLECTION + " AND c.slug = :slug" + MATCH + ")";
        String order = """
                (SELECT cl.sort_order FROM collection_listing cl JOIN collection c ON c.id = cl.collection_id
                 WHERE c.city_code = :city AND c.slug = :slug AND c.rule_mode IN ('MANUAL', 'HYBRID')
                   AND cl.listing_id = l.id) ASC NULLS LAST, l.published_at DESC, l.id DESC
                """;
        CatalogSelection selection = new CatalogSelection(predicate, order, Map.of("slug", slug));
        PageResult<ListingCardResponse> result = cards.page(scope, selection, page);
        return new CollectionDetail(metadata, result);
    }
}
