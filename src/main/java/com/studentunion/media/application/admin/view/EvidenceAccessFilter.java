package com.studentunion.media.application.admin.view;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;

/**
 * 显式城市、访问对象与操作人条件取交集，时间边界采用 UTC 半开区间。
 *
 * @param assetId 精确匹配私有资产 UUID，为空表示不按资产筛选
 * @param reportId 精确匹配报告 UUID，为空表示不按报告筛选
 * @param actorUserId 精确匹配访问者账号 UUID，为空表示不按账号筛选
 * @param city 精确匹配审计记录的城市，为空表示查询所有城市
 * @param action 选取的凭证操作类型，为空表示不限类型
 * @param granted 是否仅查询放行或拒绝记录，为空时包含两者
 * @param from 访问发生时间的 UTC 下界，含边界，为空表示不限起点
 * @param to 访问发生时间的 UTC 上界，不含边界，为空表示不限终点
 */
public record EvidenceAccessFilter(
        @Nullable UUID assetId,
        @Nullable UUID reportId,
        @Nullable UUID actorUserId,
        @Nullable CityCode city,
        @Nullable EvidenceAccessAction action,
        @Nullable Boolean granted,
        @Nullable Instant from,
        @Nullable Instant to) {
    /** @throws IllegalArgumentException 起始时间晚于结束时间 */
    public EvidenceAccessFilter {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("起始时间不能晚于结束时间");
        }
    }
}
