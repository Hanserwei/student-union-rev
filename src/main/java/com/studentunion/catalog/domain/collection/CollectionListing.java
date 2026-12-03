package com.studentunion.catalog.domain.collection;

import java.util.UUID;

import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.CatalogValues;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.shared.domain.CityCode;

/** 手工选入项记录其城市及显示顺序，同城复合外键同时校验专区与档案的归属。 */
@Table("collection_listing")
record CollectionListing(CityCode cityCode, AggregateReference<Listing, UUID> listingId, int sortOrder) {

    CollectionListing {
        CatalogValues.order(sortOrder);
    }
}
