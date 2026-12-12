package com.studentunion.catalog.domain.listing;

/**
 * 审核人员对本版资料的独立结论，客户端声明不能替代人工核验。
 *
 * @param lawfulContentConfirmed 审核人员是否确认本版内容合法
 * @param consentConfirmed 审核人员是否确认已取得本版资料公开所需授权
 */
public record ReviewFindings(
        boolean lawfulContentConfirmed,
        boolean consentConfirmed) {

    /** 仅在内容合法且发布授权有效时允许通过。 */
    public boolean approved() {
        return lawfulContentConfirmed && consentConfirmed;
    }
}
