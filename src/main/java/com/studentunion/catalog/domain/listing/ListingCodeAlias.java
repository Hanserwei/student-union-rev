package com.studentunion.catalog.domain.listing;

import java.util.Objects;

import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.CatalogPath;
import com.studentunion.shared.domain.CityCode;

/** 改号前的历史编号随档案聚合持久化，同一城市内只能指向一份档案。 */
@Table("listing_code_alias")
record ListingCodeAlias(CityCode cityCode, String aliasCode) {

    ListingCodeAlias {
        Objects.requireNonNull(cityCode, "历史编号所属城市");
        CatalogPath.segment(aliasCode);
    }
}
