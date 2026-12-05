package com.studentunion.catalog.domain.collection;

import java.util.UUID;

import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.CatalogValues;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.shared.domain.CityCode;

/**
 * 手工选入项记录其城市及显示顺序，同城复合外键同时校验专区与档案的归属。
 *
 * @param cityCode 专区所属城市代码，手工选入的档案须归属同城
 * @param listingId 运营手工选入专区的同城档案标识
 * @param sortOrder 手工选入档案的非负展示顺序，数值越小越靠前
 */
@Table("collection_listing")
record CollectionListing(
        CityCode cityCode,
        AggregateReference<Listing, UUID> listingId,
        int sortOrder) {

    CollectionListing {
        CatalogValues.order(sortOrder);
    }
}
