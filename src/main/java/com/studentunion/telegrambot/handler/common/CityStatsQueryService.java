package com.studentunion.telegrambot.handler.common;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.catalog.api.CatalogAdminStatsSnapshot;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.content.api.ContentStatsSnapshot;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.media.api.MediaStatsSnapshot;
import com.studentunion.region.CitySummary;
import com.studentunion.region.api.RegionOpsPort;
import com.studentunion.report.api.ReportAdminStatsSnapshot;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.telegrambot.banner.ReviewMetrics;
import com.studentunion.telegrambot.handler.OperatorText;

/** 审核目录随分城授权变动，每次交互均以当前操作者重新获取。管理统计允许显式查询停用城市。 */
@Component
final class CityStatsQueryService {
    private final RegionOpsPort regions;
    private final CatalogOpsPort catalog;
    private final ReportOpsPort reports;
    private final ContentOpsPort content;
    private final MediaOpsPort media;

    CityStatsQueryService(RegionOpsPort regions, CatalogOpsPort catalog, ReportOpsPort reports,
            ContentOpsPort content, MediaOpsPort media) {
        this.regions = regions;
        this.catalog = catalog;
        this.reports = reports;
        this.content = content;
        this.media = media;
    }

    /** 先限定授权目录，无分城时绝不回退到全站查询。 */
    List<CitySummary> reviewCities(CurrentUser actor, @Nullable CityCode requested) {
        return regions.reviewCities(actor).stream()
                .filter(city -> requested == null || city.cityCode().equals(requested.value())).toList();
    }

    /** 各授权城市分别复核权限并取得四项计数。 */
    WorkspaceSummary reviewSummary(CurrentUser actor, @Nullable CityCode requested, boolean home) {
        List<CitySummary> cities = reviewCities(actor, requested);
        ReviewMetrics total = new ReviewMetrics(0, 0, 0, 0);
        StringBuilder details = new StringBuilder();
        for (CitySummary city : cities) {
            var code = new CityCode(city.cityCode());
            ReviewMetrics counts = ReviewMetrics.from(reports.reviewStats(actor, code),
                    catalog.reviewStats(actor, code));
            total = total.plus(counts);
            if (!home && details.length() < 240) {
                details.append("\n%s · 待审档案 %d，待审报告 %d".formatted(label(city), counts.listings(), counts.reports()));
            }
        }
        String heading = "合计 · 待审档案 %d，待审报告 %d".formatted(total.listings(), total.reports());
        String scope = requested == null ? "授权城市" : requested.value();
        if (home && !cities.isEmpty()) {
            details.append("\n带凭证待审 %d · 今日通过 %d".formatted(total.evidence(), total.approved()));
        }
        if (cities.isEmpty()) {
            heading = requested == null ? "暂无授权审核城市。" : "无权限查看该城市的待审统计。";
        }
        return new WorkspaceSummary(total.banner(home ? "运营工作台" : "审核中心", scope), heading + details, total.reports());
    }

    CityOverview overview(@Nullable CityCode city) {
        return new CityOverview(catalog.adminStats(city), reports.adminStats(city), media.stats(city));
    }

    /** 管理端四类可分城统计共用一个可空的城市条件，缺省时分别汇总全站。 */
    String adminSummary(@Nullable CityCode city, CityOverview overview) {
        CatalogAdminStatsSnapshot listings = overview.listings();
        ReportAdminStatsSnapshot review = overview.review();
        ContentStatsSnapshot cms = content.stats(city);
        MediaStatsSnapshot jobs = overview.jobs();

        return String.join("\n", "运营统计 · " + (city == null ? "全站" : city.value()),
                "档案 · 共 %d，已发布 %d，待核验 %d，营业 %d，已发布专区 %d".formatted(
                        listings.totalListings(), listings.publishedListings(), listings.pendingComplianceListings(),
                        listings.openAvailabilityListings(), listings.publishedCollections()),
                "报告 · 待审 %d，其中带凭证 %d，今日通过 %d，已驳回 %d".formatted(
                        review.pendingCount(), review.pendingWithEvidenceCount(), review.approvedTodayCount(),
                        review.rejectedCount()),
                "内容 · 生效通知 %d，已发布公告 %d，问答 %d，娱乐 %d".formatted(
                        cms.activeNotices(), cms.publishedAnnouncements(), cms.publishedFaqs(),
                        cms.publishedEntertainments()),
                "私有凭证运维 · 待处理 %d，处理中 %d，失败 %d，到期待销毁 %d，超时未认领 %d，近 24 小时拒绝访问 %d".formatted(
                        jobs.pendingJobCount(), jobs.processingJobCount(), jobs.failedJobCount(),
                        jobs.expiredPendingPurgeCount(), jobs.orphanPendingPurgeCount(),
                        jobs.deniedAccessLast24hCount()));
    }

    static String label(CitySummary city) {
        return OperatorText.summary(city.name(), 20) + "（" + city.cityCode() + "）";
    }
}
