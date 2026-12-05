package com.studentunion.catalog.application.collection;

import com.studentunion.catalog.application.browse.ListingCardResponse;
import com.studentunion.shared.domain.PageResult;

/**
 * 专题说明与同一只读快照中的档案分页。
 *
 * @param collection 包含专区展示文案、封面和可见档案总数的入口信息
 * @param listings 专区内符合公开条件的档案分页，计数与卡片取自同一读快照
 */
public record CollectionDetail(
        CollectionCard collection,
        PageResult<ListingCardResponse> listings) {
}
