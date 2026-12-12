package com.studentunion.telegrambot.banner;

import java.util.List;

import com.studentunion.catalog.api.CatalogReviewStatsSnapshot;
import com.studentunion.report.api.ReportReviewStatsSnapshot;

/**
 * 审核员只使用授权城市的审核端口快照，不访问全站管理员统计。
 * @param reports 待审报告数
 * @param evidence 待审中附有凭证的报告数
 * @param listings 待核验档案数
 * @param approved UTC 今日通过决策数
 */
public record ReviewMetrics(long reports, long evidence, long listings, long approved) {
    /** 按当前城市的两份统计组成一组指标。 */
    public static ReviewMetrics from(ReportReviewStatsSnapshot reports, CatalogReviewStatsSnapshot listings) {
        return new ReviewMetrics(reports.pendingCount(), reports.pendingWithEvidenceCount(), listings.pendingCount(),
                reports.approvedTodayCount());
    }

    /** 合并互不重叠的授权城市，供审核员首页使用。 */
    public ReviewMetrics plus(ReviewMetrics other) {
        return new ReviewMetrics(reports + other.reports, evidence + other.evidence,
                listings + other.listings, approved + other.approved);
    }

    /** 仅输出计数，凭证本身和审核理由不进入图片。 */
    public BannerSpec banner(String title, String scope) {
        return new BannerSpec(title, scope, "人工审核 · 请在审核台核对凭证与授权", BannerTone.PENDING, List.of(
                BannerMetric.pending("待审报告", reports), BannerMetric.pending("带凭证待审", evidence),
                BannerMetric.pending("待核验档案", listings), new BannerMetric("今日通过", approved, BannerTone.GOOD)));
    }
}
