package com.studentunion.shared.audit;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;

/**
 * 审计精确检索条件。时间使用 UTC 半开区间，可只给一侧边界。
 *
 * @param actorUserId 精确筛选操作者账号 UUID，为空表示不限操作者
 * @param module 精确筛选产生审计的业务模块，为空表示不限模块
 * @param action 精确筛选审计动作编码，为空表示不限动作
 * @param targetType 精确筛选被操作的资源类型，为空表示不限类型
 * @param targetId 精确筛选被操作的资源标识，为空表示不限资源
 * @param cityCode 精确筛选记录归属的城市代码，为空表示检索全站操作
 * @param from 审计发生时间的 UTC 下界，含边界，为空表示无起点限制
 * @param to 审计发生时间的 UTC 上界，不含边界，为空表示无终点限制
 */
public record AdminAuditFilter(
        @Nullable UUID actorUserId,
        @Nullable String module,
        @Nullable String action,
        @Nullable String targetType,
        @Nullable String targetId,
        @Nullable String cityCode,
        @Nullable Instant from,
        @Nullable Instant to) {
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
