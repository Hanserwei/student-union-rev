package com.studentunion.incentive.api;

import java.util.List;
import java.util.UUID;

/**
 * 会员核账快照。未开户时各项余额为零，查询不会触发开户。
 *
 * @param userId 积分与信誉账户所属会员的站内标识
 * @param availablePoints 当前可支配的整数积分
 * @param frozenPoints 当前用作竞拍担保的冻结积分
 * @param reputationScore 会员当前的非负信誉值
 * @param recentPointsEntries 最近至多五笔积分流水，按发生时刻和分录标识倒序排列
 */
public record IncentiveAccountSnapshot(
        UUID userId,
        long availablePoints,
        long frozenPoints,
        long reputationScore,
        List<PointsLedgerSummary> recentPointsEntries) {

    /** 固化查询时的流水顺序，避免调用方后续改动影响核账结果。 */
    public IncentiveAccountSnapshot {
        recentPointsEntries = List.copyOf(recentPointsEntries);
    }
}
