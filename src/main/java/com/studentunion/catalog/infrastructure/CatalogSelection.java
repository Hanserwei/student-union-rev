package com.studentunion.catalog.infrastructure;

import java.util.HashMap;
import java.util.Map;

import com.studentunion.catalog.application.browse.ListingFilter;

/**
 * 读模型内部的筛选与排序片段，动态文本仅由预定义 SQL 构成。
 *
 * @param predicate 筛选条件对应的参数化 SQL 片段，追加到可见档案查询
 * @param order 由排序选项或搜索相关性确定的 SQL 排序表达式
 * @param parameters 筛选占位符到实际绑定值的映射
 */
record CatalogSelection(
        String predicate,
        String order,
        Map<String, ?> parameters) {

    /**
     * 匹配各选中分组的数量，保证组内 OR、组间 AND；失效的选项不能静默扩大查询范围。
     */
    static CatalogSelection garage(ListingFilter filter) {
        StringBuilder clauses = new StringBuilder();
        Map<String, Object> params = new HashMap<>();
        if (filter.districtId() != null) {
            clauses.append(" AND l.district_id = :district");
            params.put("district", filter.districtId());
        }
        if (filter.availability() != null) {
            clauses.append(" AND l.availability_status = :availability");
            params.put("availability", filter.availability().name());
        }
        if (filter.quickTagCode() != null) {
            clauses.append("""
                     AND EXISTS (SELECT 1 FROM listing_tag lt JOIN tag t ON t.id = lt.tag_id
                                 JOIN tag_group g ON g.id = t.group_id
                                 WHERE lt.listing_id = l.id AND g.enabled AND t.enabled
                                   AND t.quick_filter AND t.code = :quick)
                    """);
            params.put("quick", filter.quickTagCode());
        }
        if (!filter.tagIds().isEmpty()) {
            clauses.append(TAG_SELECTION);
            params.put("tags", filter.tagIds());
            params.put("chosen", filter.tagIds().size());
        }
        // 瀑布流依赖全序：即使发布时间或价格相同，每条记录也有确定的页内位置。
        String order = switch (filter.sort()) {
            case TIME_DESC -> "l.published_at DESC, l.id DESC";
            case TIME_ASC -> "l.published_at ASC, l.id DESC";
            case PRICE_ASC -> "l.min_price_amount ASC NULLS LAST, l.id DESC";
            case PRICE_DESC -> "l.min_price_amount DESC NULLS LAST, l.id DESC";
        };
        return new CatalogSelection(clauses.toString(), order, params);
    }

    private static final String TAG_SELECTION = """
             AND (SELECT count(*) FROM tag t JOIN tag_group g ON g.id = t.group_id
                  WHERE t.id IN (:tags) AND t.enabled AND g.enabled) = :chosen
             AND (SELECT count(DISTINCT t.group_id) FROM listing_tag lt JOIN tag t ON t.id = lt.tag_id
                  WHERE lt.listing_id = l.id AND t.id IN (:tags)) =
                 (SELECT count(DISTINCT t.group_id) FROM tag t WHERE t.id IN (:tags))
            """;
}
