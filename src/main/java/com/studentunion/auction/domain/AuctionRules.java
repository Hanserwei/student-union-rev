package com.studentunion.auction.domain;

import java.util.Objects;

/** 一场拍卖发布时固定的价格、延时预算及中标资格。所有金额以整数积分表示。 */
public record AuctionRules(long startingPrice, long minBidIncrement, int antiSnipingWindowSeconds,
        int extensionStepSeconds, int maxTotalExtensionSeconds, String rewardQualificationCode,
        String rewardQualificationName) {
    /** 校验价格为正、时长非负且奖励资格可识别。 */
    public AuctionRules {
        if (startingPrice <= 0 || minBidIncrement <= 0 || antiSnipingWindowSeconds < 0
                || extensionStepSeconds < 0 || maxTotalExtensionSeconds < 0) {
            throw new IllegalArgumentException("起拍价和加价须为正，延时时长须非负");
        }
        if (Objects.requireNonNull(rewardQualificationCode).isBlank()
                || Objects.requireNonNull(rewardQualificationName).isBlank()) {
            throw new IllegalArgumentException("须指定中标资格");
        }
    }
}
