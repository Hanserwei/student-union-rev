package com.studentunion.report.domain.review;

/** 每次人工审核动作的持久化标识。 */
public enum ReviewDecision {
    /** 通过审核并发布。 */
    APPROVE,
    /** 驳回待审报告。 */
    REJECT,
    /** 撤销合规结论。 */
    REVOKE_COMPLIANCE
}
