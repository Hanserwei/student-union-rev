package com.studentunion.incentive.application.reward;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 通过报告获得基础积分，授权实拍另行奖励，只有有效的体验凭证增加信誉。
 *
 * @param referralPoints 每个首次生效的邀请关系给邀请人的非负整数积分，默认 100，零表示暂停
 * @param reportBasePoints 每篇首次通过的会员报告的非负基础积分，默认 200，信誉加成另算
 * @param verifiedReportReputation 报告的私有凭证核验通过时发给该报告作者的非负整数信誉，默认 1
 * @param authorizedMediaPoints 每篇报告另经授权素材奖励确认时给作者的非负整数积分，默认 200
 */
@ConfigurationProperties("app.incentive.rewards")
public record IncentiveRewardProperties(
        @DefaultValue("100") long referralPoints,
        @DefaultValue("200") long reportBasePoints,
        @DefaultValue("1") long verifiedReportReputation,
        @DefaultValue("200") long authorizedMediaPoints) {

    /** 零值允许暂停单项奖励，负值会将奖励变成扣款，因此拒绝。 */
    public IncentiveRewardProperties {
        if (referralPoints < 0 || reportBasePoints < 0 || verifiedReportReputation < 0 || authorizedMediaPoints < 0) {
            throw new IllegalArgumentException("奖励值不能为负数");
        }
    }

    /** 以本次记账前的信誉计算基础分加成，每点 2%，最高 100%，四舍五入至整数。 */
    long reputationBonus(long reputation) {
        long percent = Math.min(reputation, 50) * 2;
        return BigDecimal.valueOf(reportBasePoints).multiply(BigDecimal.valueOf(percent, 2))
                .setScale(0, RoundingMode.HALF_UP).longValueExact();
    }
}
