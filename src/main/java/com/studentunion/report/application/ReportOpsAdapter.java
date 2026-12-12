package com.studentunion.report.application;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.report.api.ReportAdminStatsSnapshot;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.report.api.ReportPinSnapshot;
import com.studentunion.report.api.ReportQueueBrief;
import com.studentunion.report.api.ReportReviewSnapshot;
import com.studentunion.report.api.ReportReviewStatsSnapshot;
import com.studentunion.report.application.admin.AdminReportStats;
import com.studentunion.report.application.admin.ReportPinResult;
import com.studentunion.report.application.admin.ReportPinService;
import com.studentunion.report.application.review.ReviewStats;
import com.studentunion.report.application.view.ReviewQueueItem;
import com.studentunion.report.application.view.ReviewReportDetail;
import com.studentunion.report.infrastructure.ReviewQueueReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.OperationReason;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.security.CurrentUserResolver;

/** 按白名单裁剪报告工作台投影，沿用原用例的分城授权、凭证访问审计和决策事务。 */
@Component
class ReportOpsAdapter implements ReportOpsPort {
    private static final int EXCERPT_LIMIT = 120;
    private static final Pattern SENSITIVE_TEXT = Pattern.compile(
            "(?i)password|passwd|token|secret|bearer|cookie|authorization|密码|令牌|密钥|微信|电话|"
                    + "https?:|www\\.|[@/\\\\]|[0-9]{7,}");

    private final ReviewReadService reads;
    private final ReportReviews reviews;
    private final ReportPinService pins;
    private final ReviewQueueReader queue;
    private final CurrentUserResolver actors;

    ReportOpsAdapter(ReviewReadService reads, ReportReviews reviews, ReportPinService pins,
            ReviewQueueReader queue, CurrentUserResolver actors) {
        this.reads = reads;
        this.reviews = reviews;
        this.pins = pins;
        this.queue = queue;
        this.actors = actors;
    }

    @Override
    public ReportAdminStatsSnapshot adminStats(@Nullable CityCode city) {
        // 跨模块直接调用统计读模型时，没有管理路由代为校验角色。
        if (!actors.resolve().hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("报告运营统计仅允许管理员查看");
        }
        AdminReportStats stats = queue.stats(city);
        return new ReportAdminStatsSnapshot(
                stats.pendingCount(), stats.pendingWithEvidenceCount(),
                stats.approvedCount(), stats.approvedTodayCount(), stats.rejectedCount(), stats.revokedCount());
    }

    @Override
    public ReportReviewStatsSnapshot reviewStats(CurrentUser actor, CityCode city) {
        ReviewStats stats = reads.stats(city, actor);
        return new ReportReviewStatsSnapshot(stats.pendingCount(), stats.pendingWithEvidenceCount(),
                stats.approvedTodayCount(), stats.revokedCount());
    }

    @Override
    public PageResult<ReportQueueBrief> pendingQueue(CurrentUser actor, CityCode city, PageQuery page) {
        PageResult<ReviewQueueItem> result = reads.pending(city, actor, page);
        List<ReportQueueBrief> items = result.items().stream()
                .map(item -> new ReportQueueBrief(
                        item.reportId(), item.listingId(), item.displayCode(), item.stageName(),
                        excerpt(item.excerpt()), item.evidenceCount(), item.anonymous(), item.guestSubmission(),
                        item.createdAt(), item.version()))
                .toList();
        return new PageResult<>(items, result.query(), result.totalElements());
    }

    @Override
    public ReportReviewSnapshot reviewDetail(CurrentUser actor, CityCode city, UUID reportId) {
        ReviewReportDetail detail = reads.detail(reportId, city, actor);
        return new ReportReviewSnapshot(
                detail.reportId(), detail.listingId(), detail.displayCode(), detail.stageName(),
                excerpt(detail.content().experienceText()), detail.evidences().size(),
                detail.anonymous(), detail.guestSubmission(),
                detail.status().name(), detail.complianceStatus().name(), detail.pinned(), detail.createdAt(),
                detail.version());
    }

    @Override
    public long rejectReport(CurrentUser actor, CityCode city, UUID reportId, long expectedVersion, String reason) {
        requireReason(reason);
        return reviews.reject(reportId, city, actor, reason, expectedVersion);
    }

    @Override
    public void revokeReport(CurrentUser actor, CityCode city, UUID reportId, long expectedVersion, String reason) {
        requireReason(reason);
        reviews.revokeCompliance(reportId, city, actor, reason, expectedVersion);
    }

    @Override
    public ReportPinSnapshot pinReport(UUID reportId, boolean pinned, long expectedVersion, @Nullable String cityCode,
            CurrentUser actor) {
        ReportPinResult result = pins.pin(reportId, pinned, expectedVersion, cityCode, actor);
        return new ReportPinSnapshot(result.pinned(), result.version());
    }

    /** 与队列 SQL 的 left(..., 120) 对齐，避免截断代理对。投稿人可能在自由文本中夹带联系信息或链接。 */
    private static String excerpt(String text) {
        int length = Math.min(EXCERPT_LIMIT, text.codePointCount(0, text.length()));
        String summary = text.substring(0, text.offsetByCodePoints(0, length));
        if (SENSITIVE_TEXT.matcher(summary).find()) {
            return "（摘要已隐去）";
        }
        return summary.replaceAll("[\\p{Cc}\\p{Zl}\\p{Zp}]", " ").strip();
    }

    private static void requireReason(String reason) {
        if (!OperationReason.valid(reason)) {
            throw new BusinessException("审核理由须为 1 至 500 个非空白字符");
        }
    }
}
