package com.studentunion.report.domain.review;

/** 已审核版本的成年资格、授权及内容合规结论。 */
public enum ComplianceStatus {
    /** 尚未核实。 */
    PENDING,
    /** 本版内容已核验。 */
    VERIFIED,
    /** 授权或合规结论失效，立即停止公开。 */
    REVOKED
}
