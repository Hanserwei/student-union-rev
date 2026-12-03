package com.studentunion.report.domain.review;

/** 人工审核结论。 */
public enum ReviewStatus {
    /** 等待审核。 */
    PENDING_REVIEW,
    /** 审核已通过，公开读取仍需有效合规结论。 */
    APPROVED,
    /** 已驳回，仅作者可查看反馈。 */
    REJECTED
}
