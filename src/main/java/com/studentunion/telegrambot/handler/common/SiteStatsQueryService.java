package com.studentunion.telegrambot.handler.common;

import java.util.List;
import java.util.stream.LongStream;

import org.springframework.stereotype.Component;

import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.auction.api.AuctionStatsSnapshot;
import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityStatsSnapshot;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.api.IncentiveStatsSnapshot;
import com.studentunion.region.api.RegionOpsPort;
import com.studentunion.region.api.RegionStatsSnapshot;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.shared.system.PublicationStats;
import com.studentunion.telegrambot.banner.BannerMetric;
import com.studentunion.telegrambot.banner.BannerSpec;
import com.studentunion.telegrambot.banner.BannerTone;

/** 仅管理员菜单使用的全站指标。指定城市时也须单独标明这些数字的全站口径。 */
@Component
final class SiteStatsQueryService {
    private final RegionOpsPort regions;
    private final IdentityOpsPort identities;
    private final IncentiveOpsPort incentives;
    private final AuctionOpsPort auctions;
    private final ModulithEventOpsService events;

    SiteStatsQueryService(RegionOpsPort regions, IdentityOpsPort identities, IncentiveOpsPort incentives,
            AuctionOpsPort auctions, ModulithEventOpsService events) {
        this.regions = regions;
        this.identities = identities;
        this.incentives = incentives;
        this.auctions = auctions;
        this.events = events;
    }

    /** 各模块按自己的统计时刻读取，事件只展示投递健康计数。 */
    WorkspaceSummary home(CityOverview city) {
        PublicationStats publications = events.stats();
        AuctionStatsSnapshot auction = auctions.stats();
        // 日榜按天统计，事件和任务按条统计。首页只计有异常的类别，避免把不同单位直接相加。
        long issues = LongStream.of(publications.failedCount(), publications.stalePublishedCount(),
                city.jobs().failedJobCount(), incentives.stats().unsettledSpeechDays(),
                auction.duePendingSettlementCount()).filter(count -> count > 0).count();
        long reports = city.review().pendingCount();
        long listings = city.listings().pendingComplianceListings();
        String health = issues == 0 ? "正常" : issues + " 项异常";
        var banner = new BannerSpec("运营工作台", "全站", "管理员 · 待办与系统健康", BannerTone.INFO, List.of(
                BannerMetric.pending("待审报告", reports), BannerMetric.pending("待核验档案", listings),
                issues == 0
                        ? new BannerMetric("系统健康", "正常", BannerTone.GOOD)
                        : BannerMetric.failures("系统异常项", issues),
                new BannerMetric("活跃竞拍", auction.activeOpenCount(), BannerTone.INFO)));
        String text = "待审报告 %d · 待核验档案 %d\n系统%s · 活跃竞拍 %d 场".formatted(
                reports, listings, health, auction.activeOpenCount());
        return new WorkspaceSummary(banner, text, reports);
    }

    String summary() {
        RegionStatsSnapshot region = regions.stats();
        IdentityStatsSnapshot users = identities.stats();
        IncentiveStatsSnapshot points = incentives.stats();
        AuctionStatsSnapshot auction = auctions.stats();
        PublicationStats publications = events.stats();

        return String.join("\n", "全站概况 · 地区 · 启用城市 %d/%d，启用行政区 %d/%d".formatted(
                region.enabledCities(), region.totalCities(), region.enabledDistricts(),
                region.totalDistricts()),
                "会员 · 共 %d，启用 %d，已绑定 Telegram %d，近 24 小时新增 %d".formatted(
                        users.totalUsers(), users.activeUsers(), users.telegramBoundUsers(), users.newUsersLast24h()),
                "激励 · 账户 %d，可用积分 %d，冻结积分 %d，未结算日榜 %d".formatted(
                        points.totalAccounts(), points.totalAvailablePoints(), points.totalFrozenPoints(),
                        points.unsettledSpeechDays()),
                "竞拍 · 未截止 %d，待交割 %d，已交割 %d，冻结积分 %d".formatted(
                        auction.activeOpenCount(), auction.duePendingSettlementCount(), auction.settledCount(),
                        auction.totalHeldPoints()),
                "Modulith 事件 · 未完成 %d，失败 %d，处理中 %d，积压 %d，近 24 小时完成 %d".formatted(
                        publications.incompleteCount(), publications.failedCount(), publications.processingCount(),
                        publications.stalePublishedCount(), publications.completedLast24hCount()));
    }
}
