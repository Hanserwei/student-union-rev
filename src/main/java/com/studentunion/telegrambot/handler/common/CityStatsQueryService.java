package com.studentunion.telegrambot.handler.common;

import java.util.List;
import java.util.stream.Collectors;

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

    /** 身份卡只使用城市名称与代码，排除站点域名与联系入口。 */
    String reviewCities(CurrentUser actor) {
        List<CitySummary> cities = regions.reviewCities(actor);
        return cities.isEmpty()
                ? "暂无授权审核城市"
                : cities.stream()
                        .map(CityStatsQueryService::label)
                        .collect(Collectors.joining("\n"));
    }

    /** 先限定授权目录，再向各模块查询待审量。无分城时绝不回退到全站查询。 */
    String reviewSummary(CurrentUser actor, @Nullable CityCode requested) {
        List<CitySummary> cities = regions.reviewCities(actor).stream()
                .filter(city -> requested == null || city.cityCode().equals(requested.value()))
                .toList();
        if (cities.isEmpty()) {
            return requested == null ? "暂无授权审核城市。" : "无权限查看该城市的待审统计，请用 /whoami 核对授权城市。";
        }

        long listings = 0;
        long pendingReports = 0;
        var details = new StringBuilder();
        for (CitySummary city : cities) {
            var code = new CityCode(city.cityCode());
            long listingCount = catalog.reviewStats(actor, code).pendingCount();
            long reportCount = reports.reviewStats(actor, code).pendingCount();
            listings += listingCount;
            pendingReports += reportCount;
            details.append("\n%s · 待审档案 %d，待审报告 %d".formatted(label(city), listingCount, reportCount));
        }
        String heading = cities.size() == 1 ? "审核统计" : "合计 · 待审档案 %d，待审报告 %d".formatted(listings, pendingReports);
        return heading + details;
    }

    /** 管理端四类可分城统计共用一个可空的城市条件，缺省时分别汇总全站。 */
    String adminSummary(@Nullable CityCode city) {
        CatalogAdminStatsSnapshot listings = catalog.adminStats(city);
        ReportAdminStatsSnapshot review = reports.adminStats(city);
        ContentStatsSnapshot cms = content.stats(city);
        MediaStatsSnapshot jobs = media.stats(city);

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

    private static String label(CitySummary city) {
        return city.name() + "（" + city.cityCode() + "）";
    }
}
