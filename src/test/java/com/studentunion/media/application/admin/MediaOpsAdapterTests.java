package com.studentunion.media.application.admin;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationAdvisorProxyFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.media.api.MediaJobBrief;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.media.api.MediaPurgeSnapshot;
import com.studentunion.media.api.MediaStatsSnapshot;
import com.studentunion.media.application.admin.view.EvidencePurgeResult;
import com.studentunion.media.application.admin.view.MediaJobStatus;
import com.studentunion.media.application.admin.view.MediaJobSummary;
import com.studentunion.media.application.admin.view.MediaOpsStats;
import com.studentunion.media.infrastructure.admin.MediaOpsReader;
import com.studentunion.media.infrastructure.admin.MediaOpsStatsReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.security.CurrentUserResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("媒体运维端口")
class MediaOpsAdapterTests {
    private static final CurrentUser ADMIN = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private static final CityCode CITY = new CityCode("cd");
    private static final UUID JOB = UUID.randomUUID();
    private static final Instant UPDATED = Instant.parse("2026-04-01T12:00:00Z");
    private static final Instant EXPIRES = UPDATED.plusSeconds(3600);

    private final MediaOpsStatsReader stats = mock(MediaOpsStatsReader.class);
    private final MediaOpsReader jobs = mock(MediaOpsReader.class);
    private final MediaJobRetryService retries = mock(MediaJobRetryService.class);
    private final EvidenceMaintenance maintenance = mock(EvidenceMaintenance.class);
    private final CurrentUserResolver actors = new CurrentUserResolver(new AuthenticationTrustResolverImpl());
    private final MediaOpsPort port = AuthorizationAdvisorProxyFactory.withDefaults().proxy(
            new MediaOpsAdapter(stats, jobs, retries, maintenance, actors));

    @BeforeEach
    void authenticateAdmin() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(ADMIN.principalId(), null, ActorRole.ADMIN.authority()));
    }

    @AfterEach
    void clearActor() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("省略城市时返回全站各队列和拒绝访问计数")
    void readsGlobalStats() {
        when(stats.stats(null)).thenReturn(new MediaOpsStats(2, 3, 5, 7, 11, 13));

        assertThat(port.stats(null)).isEqualTo(new MediaStatsSnapshot(2, 3, 5, 7, 11, 13));
    }

    @Test
    @DisplayName("仅筛选指定城市的失败任务，保留分页信息并严格限制可序列化字段")
    void listsOnlyFailedJobMetadata() {
        PageQuery page = PageQuery.of(1, 2);
        MediaJobSummary failed = job(MediaJobStatus.FAILED, 3);
        when(jobs.jobs(MediaJobStatus.FAILED, CITY, null, page))
                .thenReturn(new PageResult<>(List.of(failed), page, 3));

        PageResult<MediaJobBrief> result = port.failedJobs(CITY, page);

        var brief = new MediaJobBrief(JOB, "cd", "FAILED", 3, 3, EXPIRES, UPDATED);
        assertThat(result).isEqualTo(new PageResult<>(List.of(brief), page, 3));
        JsonNode json = JsonMapper.builder().build().valueToTree(result.items().getFirst());
        assertThat(json.propertyNames()).containsExactlyInAnyOrder("jobId", "cityCode", "status",
                "attempts", "maxAttempts", "retentionExpiresAt", "updatedAt");
    }

    @Test
    @DisplayName("重试透传任务、原因和当前操作者，返回重置后的任务状态")
    void retriesJob() {
        when(retries.retry(JOB, "存储服务已恢复", ADMIN)).thenReturn(job(MediaJobStatus.PENDING, 0));

        MediaJobBrief result = port.retryJob(JOB, "存储服务已恢复", ADMIN);

        assertThat(result).isEqualTo(new MediaJobBrief(JOB, "cd", "PENDING", 0, 3, EXPIRES, UPDATED));
    }

    @Test
    @DisplayName("任务重试时保留原服务的保留期冲突")
    void propagatesRetryConflict() {
        var conflict = new ConflictException("凭证已到期");
        when(retries.retry(JOB, "重新处理", ADMIN)).thenThrow(conflict);

        assertThatThrownBy(() -> port.retryJob(JOB, "重新处理", ADMIN)).isSameAs(conflict);
    }

    @ParameterizedTest
    @CsvSource({"true, 2", "false, 0"})
    @DisplayName("清理按原配额和开关执行，跳过孤立凭证时也保留该队列的剩余提示")
    void purgesWithIndependentQueues(boolean includeOrphans, int purgedOrphans) {
        when(maintenance.purge(12, includeOrphans, "例行清理", ADMIN))
                .thenReturn(new EvidencePurgeResult(7, purgedOrphans, false, true));

        MediaPurgeSnapshot result = port.purgeExpired(12, includeOrphans, "例行清理", ADMIN);

        assertThat(result).isEqualTo(new MediaPurgeSnapshot(7, purgedOrphans, false, true));
    }

    @Test
    @DisplayName("审核员无权查看全站失败队列")
    void deniesReviewer() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(UUID.randomUUID().toString(), null, ActorRole.REVIEWER.authority()));

        assertThatThrownBy(() -> port.failedJobs(null, PageQuery.of(0))).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(jobs);
    }

    @Test
    @DisplayName("不能以另一位管理员的身份提交清理审计")
    void rejectsMismatchedActorBeforePurge() {
        var other = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));

        assertThatThrownBy(() -> port.purgeExpired(12, true, "清理到期凭证", other))
                .isInstanceOf(ForbiddenException.class);

        verifyNoInteractions(maintenance);
    }

    @Test
    @DisplayName("空白原因在任何凭证销毁前被拒绝")
    void rejectsBlankReasonBeforePurge() {
        assertThatThrownBy(() -> port.purgeExpired(12, true, "   ", ADMIN)).isInstanceOf(BusinessException.class);

        verifyNoInteractions(maintenance);
    }

    @Test
    @DisplayName("过长原因不会交给任务重试服务")
    void rejectsOversizedReasonBeforeRetry() {
        assertThatThrownBy(() -> port.retryJob(JOB, "字".repeat(501), ADMIN)).isInstanceOf(BusinessException.class);

        verifyNoInteractions(retries);
    }

    private static MediaJobSummary job(MediaJobStatus status, int attempts) {
        return new MediaJobSummary(
                JOB, UUID.randomUUID(), "PREVIEW",
                status, attempts, 3, status == MediaJobStatus.FAILED ? "凭证读取或重编码失败" : null, UPDATED,
                CITY.value(), UUID.randomUUID(), status.name(), EXPIRES, null,
                UPDATED.minusSeconds(60), UPDATED);
    }
}
