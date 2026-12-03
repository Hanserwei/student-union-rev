package com.studentunion.incentive.application.reward;

import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 邀请、报告、凭证与累计篇数的奖励字典，各金额可置零以暂停对应奖励。 */
@ConfigurationProperties("app.incentive.rewards")
public record IncentiveRewardProperties(long referralPoints,
        long reportBasePoints, long reportBaseReputation,
        long evidencePoints, long evidenceReputation,
        Map<Integer, Long> milestones) {

    /** 拒绝负数奖励和无效篇数；自定义里程碑映射整体替换默认规则。 */
    public IncentiveRewardProperties(@DefaultValue("100") long referralPoints,
            @DefaultValue("50") long reportBasePoints, @DefaultValue("1") long reportBaseReputation,
            @DefaultValue("30") long evidencePoints, @DefaultValue("1") long evidenceReputation,
            @Nullable Map<Integer, Long> milestones) {
        if (referralPoints < 0 || reportBasePoints < 0 || reportBaseReputation < 0
                || evidencePoints < 0 || evidenceReputation < 0) {
            throw new IllegalArgumentException("奖励值不能为负数");
        }
        this.referralPoints = referralPoints;
        this.reportBasePoints = reportBasePoints;
        this.reportBaseReputation = reportBaseReputation;
        this.evidencePoints = evidencePoints;
        this.evidenceReputation = evidenceReputation;
        this.milestones = milestones == null ? Map.of(5, 100L, 10, 250L, 20, 500L) : Map.copyOf(milestones);
        if (this.milestones.entrySet().stream().anyMatch(entry -> entry.getKey() < 1 || entry.getValue() < 0)) {
            throw new IllegalArgumentException("里程碑篇数必须为正且奖励不能为负数");
        }
    }
}
