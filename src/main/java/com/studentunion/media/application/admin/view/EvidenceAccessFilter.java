package com.studentunion.media.application.admin.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;

/** 显式城市、访问对象与操作人条件取交集，时间边界采用 UTC 半开区间。 */
public record EvidenceAccessFilter(@Nullable UUID assetId, @Nullable UUID reportId, @Nullable UUID actorUserId,
        @Nullable CityCode city, @Nullable EvidenceAccessAction action, @Nullable Boolean granted,
        @Nullable Instant from, @Nullable Instant to) {
    /** @throws IllegalArgumentException 起始时间晚于结束时间 */
    public EvidenceAccessFilter {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("起始时间不能晚于结束时间");
        }
    }
}
