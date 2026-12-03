package com.studentunion.catalog.application.collection;

import com.studentunion.catalog.application.browse.ListingCardResponse;
import com.studentunion.shared.domain.PageResult;

/** 专题说明与同一只读快照中的档案分页。 */
public record CollectionDetail(CollectionCard collection, PageResult<ListingCardResponse> listings) {
}
