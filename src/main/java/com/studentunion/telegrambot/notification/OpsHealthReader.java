package com.studentunion.telegrambot.notification;

import org.springframework.stereotype.Component;

import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.shared.system.ModulithEventOpsService;

/** 复用各工作台的统计口径，不读取事件载荷、凭证任务明细或会员数据。 */
@Component
class OpsHealthReader {
    private final ModulithEventOpsService events;
    private final MediaOpsPort media;
    private final IncentiveOpsPort incentives;
    private final AuctionOpsPort auctions;

    OpsHealthReader(ModulithEventOpsService events, MediaOpsPort media, IncentiveOpsPort incentives,
            AuctionOpsPort auctions) {
        this.events = events;
        this.media = media;
        this.incentives = incentives;
        this.auctions = auctions;
    }

    /** 仅在管理员上下文中查询全站；任一来源异常时放弃本轮判断，避免将缺失数据解释为恢复。 */
    OpsHealthSnapshot read() {
        return new OpsHealthSnapshot(events.stats(), media.stats(null), incentives.stats(), auctions.stats());
    }
}
