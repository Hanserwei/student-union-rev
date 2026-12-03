package com.studentunion.identity.domain.referral;

/** 邀请归因从待绑定到生效的单向状态。 */
public enum ReferralStatus {
    /** 已有邀请关系，受邀者尚待绑定。 */
    PENDING_TELEGRAM_BINDING,
    /** 首次可信绑定已确认，历史归因保留。 */
    QUALIFIED
}
