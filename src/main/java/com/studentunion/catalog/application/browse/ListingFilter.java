package com.studentunion.catalog.application.browse;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;

/**
 * 请求的筛选快照，同组标签满足任一项，跨组须各有一项命中。
 *
 * @param districtId 选定的本城启用行政区，为空时不限定行政区
 * @param tagIds 筛选所选标签，同组取任一、跨组须分别命中，空集合表示不按标签筛选
 * @param quickTagCode 快捷筛选标签的字典编码，为空时不限定快捷标签
 * @param availability 选定的营业状态，为空时检索所有营业状态
 * @param sort 车库分页的价格或发布时间排序方式，同值时按档案标识倒序
 */
public record ListingFilter(
        @Nullable UUID districtId,
        Set<UUID> tagIds,
        @Nullable String quickTagCode,
        @Nullable AvailabilityStatus availability,
        ListingSort sort) {

    /** 重复选择同一标签只影响一次匹配，缺省排序由请求入口决定。 */
    public ListingFilter {
        tagIds = Set.copyOf(tagIds);
        Objects.requireNonNull(sort, "必须指定车库排序方式");
    }
}
