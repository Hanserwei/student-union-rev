package com.studentunion.catalog.domain.listing;

/** 成年主体、合法性及授权审核的结论。 */
public enum ComplianceStatus {
    /** 当前版本等待审核。 */
    PENDING,
    /** 当前版本已经审核通过。 */
    VERIFIED,
    /** 原有核验结论已撤销。 */
    REVOKED
}
