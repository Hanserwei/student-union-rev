package com.studentunion.telegrambot.handler.auction;

import java.util.List;

import org.springframework.stereotype.Component;

import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.auction.api.AuctionStatsSnapshot;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.telegrambot.banner.BannerMetric;
import com.studentunion.telegrambot.banner.BannerSpec;
import com.studentunion.telegrambot.banner.BannerTone;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.state.BotNavigation;

/** 竞拍与日榜共用的只读入口，两个处理器仍各自承担权限和写操作校验。 */
@Component
public final class AuctionDashboard {
    private final AuctionOpsPort auctions;
    private final IncentiveOpsPort incentives;
    private final BotCardPresenter presenter;

    /** 两个统计口径独立，冻结额只统计竞拍持仓。 */
    public AuctionDashboard(AuctionOpsPort auctions, IncentiveOpsPort incentives, BotCardPresenter presenter) {
        this.auctions = auctions;
        this.incentives = incentives;
        this.presenter = presenter;
    }

    /** 读取未交割、仍冻结以及 UTC 历史未结算日数量。 */
    public BannerSpec banner() {
        AuctionStatsSnapshot stats = auctions.stats();
        return new BannerSpec("竞拍与日榜", "全站", "管理员 · 交割与日结", BannerTone.PENDING, List.of(
                new BannerMetric("进行中场次", stats.activeOpenCount(), BannerTone.INFO),
                BannerMetric.pending("到期待交割", stats.duePendingSettlementCount()),
                new BannerMetric("当前冻结积分", stats.totalHeldPoints(), BannerTone.INFO),
                BannerMetric.pending("未结算日榜", incentives.stats().unsettledSpeechDays())));
    }

    /** 进入日榜时由处理器在点击时确定 UTC 今日。 */
    public List<InlineKeyboardButton> tabs(TelegramOperator operator, boolean ranking) {
        return List.of(presenter.button(operator, BotCardPresenter.tab("竞拍场次", !ranking),
                BotNavigation.to(BotNavigation.AUCTIONS)),
                presenter.button(operator, BotCardPresenter.tab("发言日榜", ranking),
                        BotNavigation.to(BotNavigation.RANKING)));
    }
}
