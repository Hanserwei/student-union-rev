package com.studentunion.telegrambot.notification;

import java.util.Locale;

import com.studentunion.auction.api.AuctionStatsSnapshot;
import com.studentunion.incentive.api.IncentiveStatsSnapshot;
import com.studentunion.media.api.MediaStatsSnapshot;
import com.studentunion.shared.system.PublicationStats;

/**
 * 四类运维指标共用一条告警，只有异常计数参与通知决策。
 * @param events 事件投递统计，失败和停滞分别观察
 * @param media 全站私有凭证任务统计
 * @param incentives 含历史 UTC 日榜积压的激励统计
 * @param auctions 按实际截止时间区分逾期场次的竞拍统计
 */
record OpsHealthSnapshot(PublicationStats events, MediaStatsSnapshot media, IncentiveStatsSnapshot incentives,
        AuctionStatsSnapshot auctions) {
    boolean healthy() {
        return events.failedCount() == 0 && events.stalePublishedCount() == 0 && media.failedJobCount() == 0
                && incentives.unsettledSpeechDays() == 0 && auctions.duePendingSettlementCount() == 0;
    }

    /** 固定字段顺序和数字格式，失败转为停滞等总量不变的变化仍能绕过旧指纹的冷却期。 */
    String fingerprint() {
        return String.format(Locale.ROOT, "%d/%d/%d/%d/%d", events.failedCount(), events.stalePublishedCount(),
                media.failedJobCount(), incentives.unsettledSpeechDays(), auctions.duePendingSettlementCount());
    }

    String message() {
        return """
                运维巡检发现异常
                /ops · Modulith 失败 %d 条，停滞 %d 条，私有凭证任务失败 %d 个
                /rank · 历史发言日榜未结算 %d 天
                /auctions · 到期待交割竞拍 %d 场""".formatted(events.failedCount(), events.stalePublishedCount(),
                media.failedJobCount(), incentives.unsettledSpeechDays(), auctions.duePendingSettlementCount());
    }
}
