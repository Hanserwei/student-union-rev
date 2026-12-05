package com.studentunion.incentive;

import java.util.Objects;
import java.util.UUID;

/**
 * 指定会员的余额快照。积分按可用与冻结分别展示，徽章和竞拍门槛仅使用信誉。
 *
 * @param userId 积分与信誉账户所属会员的站内标识
 * @param availablePoints 当前可支配的非负整数积分，已冻结的担保单独记账
 * @param frozenPoints 当前仍用作竞拍担保的非负整数积分
 * @param reputationScore 账户当前的非负整数信誉值，用于判定徽章与竞拍资格
 */
public record PointsStanding(
        UUID userId,
        long availablePoints,
        long frozenPoints,
        long reputationScore) {
    /** 任一余额为负表明账本损坏，禁止向下游传播。 */
    public PointsStanding {
        Objects.requireNonNull(userId, "会员标识不能为空");
        if (availablePoints < 0 || frozenPoints < 0 || reputationScore < 0) {
            throw new IllegalArgumentException("账户余额不能为负数");
        }
    }
}
