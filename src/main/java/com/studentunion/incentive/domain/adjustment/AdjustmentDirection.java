package com.studentunion.incentive.domain.adjustment;

/** 人工分录方向，调用方始终提交正金额。 */
public enum AdjustmentDirection {
    /** 增加余额。 */
    CREDIT,
    /** 扣减已有余额。 */
    DEBIT
}
