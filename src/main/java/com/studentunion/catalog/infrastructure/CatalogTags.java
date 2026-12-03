package com.studentunion.catalog.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.catalog.PublishedListingTag;
import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.application.browse.ListingFiltersResponse;
import com.studentunion.catalog.application.browse.TagGroupResponse;
import com.studentunion.catalog.application.browse.TagSummary;
import com.studentunion.region.DistrictSummary;

/** 已启用标签的筛选元数据和批量档案投影。 */
@Repository
public class CatalogTags {

    private final JdbcClient jdbc;

    CatalogTags(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 所有启用分组（含空分组）的标签和快捷选项共享同一有序快照。 */
    public ListingFiltersResponse filters(List<DistrictSummary> districts) {
        Map<UUID, List<TagSummary>> byGroup = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT t.* FROM tag t JOIN tag_group g ON g.id = t.group_id
                WHERE g.enabled AND t.enabled ORDER BY g.sort_order, g.id, t.sort_order, t.id
                """).query((ResultSet rs) -> {
                    byGroup.computeIfAbsent(rs.getObject("group_id", UUID.class), ignored -> new ArrayList<>())
                            .add(tag(rs));
                });
        List<TagGroupResponse> groups = jdbc.sql("""
                SELECT id, code, name, multi_select FROM tag_group WHERE enabled ORDER BY sort_order, id
                """).query((rs, row) -> {
                    UUID id = rs.getObject("id", UUID.class);
                    return new TagGroupResponse(id, rs.getString("code"), rs.getString("name"),
                            rs.getBoolean("multi_select"), List.copyOf(byGroup.getOrDefault(id, List.of())));
                }).list();
        List<TagSummary> quick = groups.stream().flatMap(group -> group.tags().stream())
                .filter(TagSummary::quickFilter).toList();
        return new ListingFiltersResponse(districts, groups, quick);
    }

    /** 一次读取整页涉及的标签，子表查询也显式限制城市、发布与核验状态。 */
    Map<UUID, List<TagSummary>> forListings(String city, List<UUID> ids) {
        Map<UUID, List<TagSummary>> byListing = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return byListing;
        }
        jdbc.sql("""
                SELECT lt.listing_id, t.id, t.code, t.name, t.description, t.support_note, t.quick_filter
                FROM listing_tag lt JOIN tag t ON t.id = lt.tag_id JOIN tag_group g ON g.id = t.group_id
                WHERE t.enabled AND g.enabled AND lt.listing_id IN (SELECT l.id
                """ + VisibleListings.FROM + """
                 AND l.id IN (:ids))
                ORDER BY g.sort_order, g.id, t.sort_order, t.id
                """).param("city", city).param("ids", ids).query((ResultSet rs) -> {
                    byListing.computeIfAbsent(rs.getObject("listing_id", UUID.class), ignored -> new ArrayList<>())
                            .add(tag(rs));
                });
        return byListing;
    }

    /** 跨城收藏只联已公开档案的启用标签；排序与车库卡片保持一致。 */
    Map<UUID, List<PublishedListingTag>> publicLabels(List<UUID> ids) {
        Map<UUID, List<PublishedListingTag>> result = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT lt.listing_id,t.id,t.code,t.name FROM listing_tag lt
                JOIN tag t ON t.id=lt.tag_id JOIN tag_group g ON g.id=t.group_id
                JOIN %s v ON v.id=lt.listing_id
                WHERE t.enabled AND g.enabled AND lt.listing_id=ANY(:ids)
                ORDER BY g.sort_order,g.id,t.sort_order,t.id
                """.formatted(PublicListingLookup.VISIBLE_IDENTITIES_VIEW)).param("ids", ids.toArray(UUID[]::new))
                .query((ResultSet rs) -> {
                    UUID listingId = rs.getObject("listing_id", UUID.class);
                    result.computeIfAbsent(listingId, ignored -> new ArrayList<>())
                            .add(new PublishedListingTag(rs.getObject("id", UUID.class),
                                    rs.getString("code"), rs.getString("name")));
                });
        return result;
    }

    private static TagSummary tag(ResultSet rs) throws SQLException {
        return new TagSummary(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("description"), rs.getString("support_note"), rs.getBoolean("quick_filter"));
    }
}
