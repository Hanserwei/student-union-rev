package com.studentunion.report.domain.review;

/** 审核员针对本次报告逐项确认的事实，凭证与素材奖励各自独立。 */
public enum ApprovalFinding {
    /** 已核实报告所涉主体成年。 */
    ADULT_VERIFIED,
    /** 已确认内容合法。 */
    CONTENT_LAWFUL,
    /** 已核实公开发布所需授权。 */
    PUBLICATION_AUTHORIZED,
    /** 已核实私有凭证有效。 */
    EVIDENCE_VERIFIED,
    /** 已确认素材符合实拍奖励条件。 */
    MEDIA_BONUS_AUTHORIZED
}
