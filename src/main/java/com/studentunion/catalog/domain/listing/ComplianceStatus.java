package com.studentunion.catalog.domain.listing;

/** 本版档案的内容合法性与发布授权审核结论。 */
public enum ComplianceStatus {
    /** 当前版本等待审核。 */
    PENDING,
    /** 当前版本已经审核通过。 */
    VERIFIED,
    /** 原有核验结论已撤销。 */
    REVOKED
}
