package com.studentunion.shared.system.resubmission;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.core.EventPublicationRegistry;
import org.springframework.modulith.events.core.TargetEventPublication;
import org.springframework.modulith.events.support.PersistentApplicationEventMulticaster;
import org.springframework.stereotype.Component;

import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 为管理员选出精确投递目标，将重投状态和监听器调用交给 Modulith。 */
@Component
public class ManualEventResubmissions {
    private static final Logger log = LoggerFactory.getLogger(ManualEventResubmissions.class);
    private static final int LIMIT = 100;
    private static final String CANDIDATE = """
            SELECT id, status, completion_attempts AS attempts,
                   completion_date IS NOT NULL AS completed FROM event_publication
            """;
    private final JdbcClient jdbc;
    private final EventPublicationRegistry registry;
    private final PersistentApplicationEventMulticaster multicaster;

    ManualEventResubmissions(JdbcClient jdbc, EventPublicationRegistry registry,
            PersistentApplicationEventMulticaster multicaster) {
        this.jdbc = jdbc;
        this.registry = registry;
        this.multicaster = multicaster;
    }

    /**
     * 重投一个指定监听器的未完成发布。
     * @throws ResourceNotFoundException 发布记录不存在
     * @throws ConflictException 已经结束、正在处理或框架未接受此次重投
     */
    public void single(UUID id) {
        PublicationCandidate candidate = jdbc.sql(CANDIDATE + " WHERE id=?").param(id)
                .query(PublicationCandidate.class).optional().orElseThrow(() -> new ResourceNotFoundException("事件发布记录不存在"));
        // PROCESSING 的监听器仍可能提交；避免与其并发执行同一业务动作。
        if (candidate.completed() || candidate.status().equals("PROCESSING")) {
            throw new ConflictException("发布已结束或正在处理");
        }
        if (dispatch(List.of(candidate)) != 1) {
            throw new ConflictException("框架未接受此次重投，请刷新发布状态");
        }
    }

    /** 按发布时间及 UUID 选取至多一百条失败记录，额外读取一行表示仍有候选。 */
    public FailedResubmissionResult failedBefore(Instant cutoff) {
        List<PublicationCandidate> candidates = jdbc.sql(CANDIDATE + """
                 WHERE completion_date IS NULL AND status='FAILED' AND publication_date<=?
                 ORDER BY publication_date, id LIMIT ?
                """).params(Timestamp.from(cutoff), LIMIT + 1).query(PublicationCandidate.class).list();
        int size = Math.min(candidates.size(), LIMIT);
        int accepted = dispatch(candidates.subList(0, size));
        return new FailedResubmissionResult(size, accepted, candidates.size() > LIMIT);
    }

    private int dispatch(List<PublicationCandidate> candidates) {
        return new ManualPublicationBatch(candidates).dispatch(registry, this::invokeListener);
    }

    private void invokeListener(TargetEventPublication publication) {
        multicaster.getTransactionalEventListeners().invoke(publication, this::missingListener);
    }

    /** 监听器可能已经撤下。交由注册表按当前失败策略记录结果，日志只关联发布与监听器标识。 */
    private void missingListener(TargetEventPublication publication) {
        log.error("事件发布 {} 对应的监听器 {} 未注册", publication.getIdentifier(), publication.getTargetIdentifier());
        registry.markFailed(publication.getEvent(), publication.getTargetIdentifier());
    }
}
