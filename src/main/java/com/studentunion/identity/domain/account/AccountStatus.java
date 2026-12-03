package com.studentunion.identity.domain.account;

/** 站内账号的认证状态，历史流水不受停用影响。 */
public enum AccountStatus {
    /** 可签发和解析有效会话。 */
    ACTIVE,
    /** 管理员停用，现有设备被登出。 */
    SUSPENDED
}
