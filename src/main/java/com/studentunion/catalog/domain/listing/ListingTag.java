package com.studentunion.catalog.domain.listing;

import java.util.UUID;

import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.catalog.domain.tag.Tag;

/** 关联表仅持有字典标识，保存聚合时不会更新共享标签。 */
@Table("listing_tag")
record ListingTag(AggregateReference<Tag, UUID> tagId) {
}
