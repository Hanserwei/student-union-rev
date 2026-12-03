package com.studentunion.shared.domain;

/**
 * 内容和媒体资产的访问级别。服务端需结合资源归属、地区与审核权限判定实际访问资格。
 */
public enum AccessLevel {
    /** 允许匿名读取经合规审核的公开字段或媒体。 */
    PUBLIC,
    /** 仅允许有效登录且满足资源访问条件的会员读取。 */
    MEMBER_ONLY,
    /** 审核凭证必须使用独立私有存储，并在每次读取时校验对象级审核权限。 */
    PRIVATE_REVIEW_EVIDENCE
}
