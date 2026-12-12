package com.studentunion.report.application;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.media.ReviewEvidenceSummary;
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
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewStatus;
import com.studentunion.report.infrastructure.ReviewQueueReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.security.CurrentUserResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("报告运营端口的授权、脱敏与委派")
class ReportOpsAdapterTests {
    private static final CityCode CITY = new CityCode("cd");
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private static final CurrentUser REVIEWER = new CurrentUser(UUID.randomUUID().toString(),
            Set.of(ActorRole.REVIEWER));
    private static final UUID REPORT = UUID.randomUUID();
    private static final UUID LISTING = UUID.randomUUID();
    private static final PageQuery PAGE = PageQuery.of(2, 5);

    private final ReviewReadService reads = mock();
    private final ReportReviews reviews = mock();
    private final ReportPinService pins = mock();
    private final ReviewQueueReader queue = mock();
    private final CurrentUserResolver actors = mock();
    private final ReportOpsPort port = new ReportOpsAdapter(reads, reviews, pins, queue, actors);

    @Test
    @DisplayName("运营端口不提供审核通过和私有凭证读取能力")
    void exposesOnlyAllowedOperations() {
        assertThat(ReportOpsPort.class.getMethods()).extracting(Method::getName)
                .containsExactlyInAnyOrder("adminStats", "reviewStats", "pendingQueue", "reviewDetail",
                        "rejectReport", "revokeReport", "pinReport");
    }

    @Nested
    @DisplayName("运营统计及置顶")
    class Admin {
        @Test
        @DisplayName("管理员全站统计分别保留累计通过数和今日通过数")
        void readsGlobalStats() {
            when(actors.resolve()).thenReturn(ADMIN);
            when(queue.stats(null)).thenReturn(new AdminReportStats(7, 2, 20, 3, 4, 1));

            assertThat(port.adminStats(null)).isEqualTo(new ReportAdminStatsSnapshot(7, 2, 20, 3, 4, 1));
        }

        @Test
        @DisplayName("审核员指定城市也不能直接读取管理统计")
        void requiresAdminForStats() {
            when(actors.resolve()).thenReturn(REVIEWER);

            assertThatThrownBy(() -> port.adminStats(CITY)).isInstanceOf(ForbiddenException.class);

            verifyNoInteractions(queue);
        }

        @Test
        @DisplayName("置顶交给原管理用例核对版本和归属，使用其保存回执")
        void delegatesPin() {
            when(pins.pin(REPORT, true, 3L, "cd", ADMIN)).thenReturn(new ReportPinResult(true, 4L));

            assertThat(port.pinReport(REPORT, true, 3L, "cd", ADMIN)).isEqualTo(new ReportPinSnapshot(true, 4L));
        }
    }

    @Nested
    @DisplayName("分城审核投影")
    class ReviewQueries {
        @Test
        @DisplayName("审核统计须经过分城授权入口")
        void readsScopedStats() {
            when(reads.stats(CITY, REVIEWER)).thenReturn(new ReviewStats(8, 4, 2, 1));

            assertThat(port.reviewStats(REVIEWER, CITY)).isEqualTo(new ReportReviewStatsSnapshot(8, 4, 2, 1));
            verifyNoInteractions(queue);
        }

        @Test
        @DisplayName("待审队列保留原分页、投稿方式和投稿时的凭证数量")
        void preservesQueueMetadata() {
            var item = new ReviewQueueItem(REPORT, LISTING, "投稿摘要", 2, Instant.EPOCH, ReviewStatus.PENDING_REVIEW,
                    ComplianceStatus.PENDING, false, 3L, "A1", "示例", true, false);
            when(reads.pending(CITY, REVIEWER, PAGE)).thenReturn(new PageResult<>(List.of(item), PAGE, 11));

            PageResult<ReportQueueBrief> page = port.pendingQueue(REVIEWER, CITY, PAGE);

            assertThat(page.query()).isEqualTo(PAGE);
            assertThat(page.totalElements()).isEqualTo(11);
            assertThat(page.items()).containsExactly(new ReportQueueBrief(
                    REPORT, LISTING, "A1", "示例", "投稿摘要", 2, true, false, Instant.EPOCH, 3L));
        }

        @Test
        @DisplayName("详情按 Unicode 码点截取摘要，私有凭证仅计数")
        void projectsOnlyExcerptAndCount() {
            String prefix = "字".repeat(119) + "📷";
            var content = new ReportContent(prefix + "后续正文", 5, 4, null, "25-34", null, null, List.of(), null);
            var evidence = new ReviewEvidenceSummary(UUID.randomUUID(), "image/png", 4096L, "READY", Instant.EPOCH);
            var detail = new ReviewReportDetail(
                    REPORT, LISTING, ReviewStatus.PENDING_REVIEW, content, List.of(evidence),
                    ComplianceStatus.PENDING, false, 3L,
                    "A1", "示例", true, false,
                    false, false, null, null, null, null, Instant.EPOCH);
            when(reads.detail(REPORT, CITY, REVIEWER)).thenReturn(detail);

            ReportReviewSnapshot snapshot = port.reviewDetail(REVIEWER, CITY, REPORT);

            assertThat(snapshot).isEqualTo(new ReportReviewSnapshot(
                    REPORT, LISTING, "A1", "示例", prefix, 1, true, false, "PENDING_REVIEW", "PENDING", false,
                    Instant.EPOCH, 3L));
        }

        @ParameterizedTest
        @ValueSource(strings = {"请查看 https://example.org/private", "联系方式 @example", "申请令牌 1234567"})
        @DisplayName("投稿摘要中夹带链接、账号或凭据时整段隐去")
        void masksSensitiveExcerpts(String text) {
            var item = new ReviewQueueItem(REPORT, LISTING, text, 0, Instant.EPOCH, ReviewStatus.PENDING_REVIEW,
                    ComplianceStatus.PENDING, false, 3L, "A1", "示例", true, true);
            when(reads.pending(CITY, REVIEWER, PAGE)).thenReturn(new PageResult<>(List.of(item), PAGE, 11));

            assertThat(port.pendingQueue(REVIEWER, CITY, PAGE).items())
                    .extracting(ReportQueueBrief::excerpt).containsExactly("（摘要已隐去）");
        }

        @Test
        @DisplayName("无权访问指定城市时不回退到管理读模型")
        void propagatesAuthorizationFailure() {
            var denied = new ForbiddenException("无本城审核权限");
            when(reads.detail(REPORT, CITY, REVIEWER)).thenThrow(denied);

            assertThatThrownBy(() -> port.reviewDetail(REVIEWER, CITY, REPORT)).isSameAs(denied);

            verifyNoInteractions(queue);
        }
    }

    @Nested
    @DisplayName("审核决策委派")
    class Decisions {
        @Test
        @DisplayName("驳回透传原因与已读版本并返回实际保存版本")
        void rejectsReport() {
            when(reviews.reject(REPORT, CITY, REVIEWER, "材料不完整", 3L)).thenReturn(4L);

            assertThat(port.rejectReport(REVIEWER, CITY, REPORT, 3L, "材料不完整")).isEqualTo(4L);
        }

        @Test
        @DisplayName("撤销合规使用本城授权的操作者、版本和原因")
        void revokesCompliance() {
            port.revokeReport(REVIEWER, CITY, REPORT, 5L, "授权已撤回");

            verify(reviews).revokeCompliance(REPORT, CITY, REVIEWER, "授权已撤回", 5L);
        }
    }
}
