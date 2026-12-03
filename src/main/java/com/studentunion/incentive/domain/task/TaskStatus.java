package com.studentunion.incentive.domain.task;

/** 进度和领取权的持久化状态。 */
public enum TaskStatus {
    /** 服务端记录的累计值尚未达到目标。 */
    IN_PROGRESS,
    /** 已达到目标，尚可领取一次。 */
    CLAIMABLE,
    /** 奖励和领取时刻已经在同一事务中确认。 */
    CLAIMED
}
