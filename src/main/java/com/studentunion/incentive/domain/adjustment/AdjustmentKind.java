package com.studentunion.incentive.domain.adjustment;

/** 订正目标账本，每次请求只允许选定一种余额。 */
public enum AdjustmentKind {
    /** 可用积分，排除冻结担保。 */
    POINTS,
    /** 会员信誉。 */
    REPUTATION
}
