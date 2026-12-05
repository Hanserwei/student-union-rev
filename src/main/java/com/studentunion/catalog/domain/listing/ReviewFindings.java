package com.studentunion.catalog.domain.listing;

/**
 * 审核人员对本版资料的三项独立结论。年龄字段与客户端声明都不能替代人工核验。
 *
 * @param adulthoodConfirmed 审核人员是否已独立核实所有相关主体均已成年
 * @param lawfulContentConfirmed 审核人员是否确认本版内容合法
 * @param consentConfirmed 审核人员是否确认已取得本版资料公开所需授权
 */
public record ReviewFindings(
        boolean adulthoodConfirmed,
        boolean lawfulContentConfirmed,
        boolean consentConfirmed) {

    /** 三项材料均核实后，才允许形成有效的通过结论。 */
    public boolean approved() {
        return adulthoodConfirmed && lawfulContentConfirmed && consentConfirmed;
    }
}
