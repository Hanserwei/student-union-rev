package com.studentunion.auction.domain;

import java.util.Objects;

/**
 * 一场拍卖发布时固定的价格、延时预算及中标资格。所有金额以整数积分表示。
 *
 * @param startingPrice 首次出价允许的最低整数积分，必须大于零
 * @param minBidIncrement 已有出价后每次必须增加的最少整数积分，必须大于零
 * @param antiSnipingWindowSeconds 截止前触发延时的时间窗秒数，非负，窗口起点包含在内
 * @param extensionStepSeconds 一次有效出价计划延长的非负秒数，实际延时受剩余预算限制
 * @param maxTotalExtensionSeconds 本场所有出价累计可延长的非负秒数，零表示不延时
 * @param rewardQualificationCode 本场将发给中标会员的非空白资格编码
 * @param rewardQualificationName 与中标资格一同登记的非空白展示名称
 */
public record AuctionRules(
        long startingPrice,
        long minBidIncrement,
        int antiSnipingWindowSeconds,
        int extensionStepSeconds,
        int maxTotalExtensionSeconds,
        String rewardQualificationCode,
        String rewardQualificationName) {
    /** 新建场次省略规则时采用工兵资格及此处的起拍价、步长与延时预算。 */
    public static final AuctionRules DEFAULTS = new AuctionRules(200, 100, 60, 30, 300, "SAPPER", "工兵");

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
