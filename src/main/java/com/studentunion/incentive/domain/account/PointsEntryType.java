package com.studentunion.incentive.domain.account;

/** 积分分录的业务原因，固定引用类型和可向会员展示的说明。 */
public enum PointsEntryType {
    /** 邀请绑定奖励。 */ REFERRAL_REWARD("REFERRAL", "邀请会员完成绑定"),
    /** 单篇通过的基础奖励。 */ REPORT_BASE("REPORT", "报告通过审核"),
    /** 已核验凭证的附加奖励。 */ REPORT_EVIDENCE_BONUS("REPORT", "报告凭证核验通过"),
    /** 累计通过篇数达到档位。 */ REPORT_MILESTONE_BONUS("REPORT", "达到报告篇数里程碑"),
    /** 已获授权公开的素材奖励，与私有凭证独立。 */ REPORT_MEDIA_BONUS("REPORT", "授权实拍奖励"),
    /** 本次报告按入账前信誉取得的额外积分。 */ REPORT_REPUTATION_BONUS("REPORT", "报告信誉加成"),
    /** 首次跨过信誉门槛。 */ REPUTATION_MILESTONE("REPUTATION", "达到信誉里程碑"),
    /** 已完成的日榜名次。 */ SPEECH_RANKING_REWARD("SPEECH_RANKING", "每日发言排行奖励"),
    /** 个人完成任务并领取。 */ TASK_REWARD("TASK", "领取任务奖励"),
    /** 活动奖励。 */ ACTIVITY_REWARD("ACTIVITY", "活动奖励"),
    /** 管理员订正可用余额，仅追加分录。 */ MANUAL_CREDIT("INCENTIVE_ACCOUNT", "管理员调增积分"),
    /** 管理员扣减可用余额，冻结担保保持原值。 */ MANUAL_DEBIT("INCENTIVE_ACCOUNT", "管理员调减积分"),
    /** 竞拍新增担保差额。 */ AUCTION_FREEZE("AUCTION", "竞拍差额冻结"),
    /** 未中标释放担保。 */ AUCTION_REFUND("AUCTION", "未中标返还冻结积分"),
    /** 以担保支付中标价。 */ AUCTION_SETTLE_DEDUCT("AUCTION", "中标结算扣除冻结积分");

    private final String referenceType;
    private final String description;

    PointsEntryType(String referenceType, String description) {
        this.referenceType = referenceType;
        this.description = description;
    }

    /** 返回本次分录关联的业务对象类别。 */
    public String referenceType() {
        return referenceType;
    }

    /** 返回可直接展示的分录原因。 */
    public String description() {
        return description;
    }

    /** 按分录的资金方向改变聚合余额，资金不足时聚合拒绝执行。 */
    public void apply(IncentiveAccount account, long amount) {
        switch (this) {
            case MANUAL_CREDIT -> account.creditAvailablePoints(amount);
            case MANUAL_DEBIT -> account.debitAvailablePoints(amount);
            case AUCTION_FREEZE -> account.freeze(amount);
            case AUCTION_REFUND -> account.refund(amount);
            case AUCTION_SETTLE_DEDUCT -> account.settle(amount);
            default -> account.rewardPoints(amount);
        }
    }
}
