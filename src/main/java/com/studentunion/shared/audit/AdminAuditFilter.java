package com.studentunion.shared.audit;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;

/** 审计精确检索条件。时间使用 UTC 半开区间，可只给一侧边界。 */
public record AdminAuditFilter(@Nullable UUID actorUserId, @Nullable String module, @Nullable String action,
        @Nullable String targetType, @Nullable String targetId, @Nullable String cityCode,
        @Nullable Instant from, @Nullable Instant to) {
    /** @throws IllegalArgumentException 城市格式有误或时间上下界颠倒 */
    public AdminAuditFilter {
        if (cityCode != null) {
            new CityCode(cityCode);
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("起始时间不能晚于结束时间");
        }
    }
}
