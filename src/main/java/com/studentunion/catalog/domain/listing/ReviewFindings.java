package com.studentunion.catalog.domain.listing;

/** 审核人员对本版资料的三项独立结论。年龄字段与客户端声明都不能替代人工核验。 */
public record ReviewFindings(boolean adulthoodConfirmed, boolean lawfulContentConfirmed, boolean consentConfirmed) {

    /** 三项材料均核实后，才允许形成有效的通过结论。 */
    public boolean approved() {
        return adulthoodConfirmed && lawfulContentConfirmed && consentConfirmed;
    }
}
