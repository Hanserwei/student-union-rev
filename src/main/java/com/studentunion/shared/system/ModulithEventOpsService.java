package com.studentunion.shared.system;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.system.resubmission.FailedResubmissionResult;
import com.studentunion.shared.system.resubmission.ManualEventResubmissions;

/** 事件运维用例。读取只使用元数据，重投由原发布对应的监听器消费并按业务幂等键去重。 */
@Service
public class ModulithEventOpsService {
    private final PublicationQueries queries;
    private final ManualEventResubmissions resubmissions;
    private final EventOpsAudit audit;
    private final CurrentUserResolver actors;
    private final Clock clock;

    ModulithEventOpsService(PublicationQueries queries, ManualEventResubmissions resubmissions, EventOpsAudit audit,
            CurrentUserResolver actors, Clock clock) {
        this.queries = queries;
        this.resubmissions = resubmissions;
        this.audit = audit;
        this.actors = actors;
        this.clock = clock;
    }

    /** 按发布时间、UUID 升序分页，条目与总数使用同一读快照。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<PublicationMetadata> incomplete(@Nullable IncompletePublicationStatus status,
            @Nullable String eventType,
            @Nullable String listenerId, PageQuery page) {
        return queries.incomplete(status, eventType, listenerId, page);
    }

    /** 查询未完成队列、最近一次投递超过五分钟的等待项和过去一天的成功完成数。 */
    @Transactional(readOnly = true)
    public PublicationStats stats() {
        return queries.stats(clock.instant());
    }

    /** 汇总和异常列表共用一次取时，避免跨过五分钟边界后多展示尚未计入统计的等待项。 */
    @Transactional(readOnly = true)
    public PublicationOverview overview() {
        Instant now = clock.instant();
        PublicationStats stats = queries.stats(now);
        return new PublicationOverview(stats, stats.failedCount() == 0 && stats.stalePublishedCount() == 0
                ? List.of()
                : queries.incidents(now));
    }

    /**
     * 重投指定发布并返回重新读到的快照；同步回执可早于监听器完成。
     * @throws ResourceNotFoundException 发布不存在
     * @throws ConflictException 发布状态已变化或框架未接受此次重投
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PublicationMetadata resubmit(UUID id, String reason) {
        CurrentUser admin = administrator();
        resubmissions.single(id);
        audit.single(admin, id, reason);
        return queries.metadata(id);
    }

    /** 有界重投达到年龄门槛的失败记录，审计记录实际认领数，包含零条的人工操作。 */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public FailedResubmissionResult resubmitFailed(int olderThanSeconds, String reason) {
        CurrentUser admin = administrator();
        FailedResubmissionResult result = resubmissions.failedBefore(clock.instant().minusSeconds(olderThanSeconds));
        audit.batch(admin, result.resubmittedCount(), reason);
        return result;
    }

    private CurrentUser administrator() {
        CurrentUser actor = actors.resolve();
        if (!actor.hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("只有管理员可以重投事件");
        }
        return actor;
    }
}
