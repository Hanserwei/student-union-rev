package com.studentunion.incentive.domain.account;

/** 信誉账本只接受核验或任务带来的信誉变动，保持积分消费与徽章资格相互独立。 */
public enum ReputationEventType {
    /** 报告通过审核。 */ REPORT_APPROVED("REPORT", "报告通过审核"),
    /** 报告凭证通过核验。 */ REPORT_EVIDENCE_VERIFIED("REPORT", "报告凭证核验通过"),
    /** 任务的信誉奖励。 */ TASK_REWARD("TASK", "领取任务信誉奖励");

    private final String referenceType;
    private final String description;

    ReputationEventType(String referenceType, String description) {
        this.referenceType = referenceType;
        this.description = description;
    }

    /** 返回信誉事实的来源类型。 */
    public String referenceType() {
        return referenceType;
    }

    /** 返回可向本人展示的信誉变动原因。 */
    public String description() {
        return description;
    }
}
