package com.studentunion.catalog.application.browse;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;

/** 请求的筛选快照，同组标签满足任一项，跨组须各有一项命中。 */
public record ListingFilter(@Nullable UUID districtId, Set<UUID> tagIds, @Nullable String quickTagCode,
        @Nullable AvailabilityStatus availability, ListingSort sort) {

    /** 重复选择同一标签只影响一次匹配，缺省排序由请求入口决定。 */
    public ListingFilter {
        tagIds = Set.copyOf(tagIds);
        Objects.requireNonNull(sort, "必须指定车库排序方式");
    }
}
