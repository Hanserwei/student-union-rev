package com.studentunion.catalog.infrastructure.admin.listing;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.catalog.ListingIdentitySummary;
import com.studentunion.catalog.ListingReferenceLookup;
import com.studentunion.shared.domain.CityCode;

/** 后台引用只选择标识列，历史报告可以解释已撤下的档案。 */
@Repository
class JdbcListingReferenceLookup implements ListingReferenceLookup {
    private final JdbcClient jdbc;

    JdbcListingReferenceLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** {@inheritDoc} */
    @Override
    public Map<UUID, ListingIdentitySummary> findIdentities(Collection<UUID> listingIds) {
        if (listingIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("SELECT id, city_code, display_code, stage_name FROM listing WHERE id IN (:ids)")
                .param("ids", listingIds)
                .query((rs, row) -> new ListingIdentitySummary(rs.getObject("id", UUID.class),
                        new CityCode(rs.getString("city_code")), rs.getString("display_code"), rs.getString("stage_name")))
                .list().stream().collect(Collectors.toUnmodifiableMap(ListingIdentitySummary::listingId, Function.identity()));
    }
}
