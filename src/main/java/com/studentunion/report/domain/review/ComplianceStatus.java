package com.studentunion.report.domain.review;

/** 已审核版本的内容合法性与发布授权核验结论。 */
public enum ComplianceStatus {
    /** 尚未核实。 */
    PENDING,
    /** 本版内容已核验。 */
    VERIFIED,
    /** 授权或合规结论失效，立即停止公开。 */
    REVOKED
}
