package com.studentunion.shared.system.resubmission;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.stereotype.Component;

import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 为管理员选出精确投递目标，将重投状态和监听器调用交给 Modulith。 */
@Component
@SuppressWarnings("removal") // 2.2 同时支持本阶段要求的单条未完成记录和按标识集合重投。
public class ManualEventResubmissions {
    private static final int LIMIT = 100;
    private static final String CANDIDATE = """
            SELECT id, coalesce(status,'PROCESSING') AS status, coalesce(completion_attempts,0) AS attempts,
                   completion_date IS NOT NULL AS completed FROM event_publication
            """;
    private final JdbcClient jdbc;
    private final IncompleteEventPublications publications;

    ManualEventResubmissions(JdbcClient jdbc, IncompleteEventPublications publications) {
        this.jdbc = jdbc;
        this.publications = publications;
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
        if (new ManualPublicationBatch(List.of(candidate)).dispatch(publications) != 1) {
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
        int accepted = new ManualPublicationBatch(candidates.subList(0, size)).dispatch(publications);
        return new FailedResubmissionResult(size, accepted, candidates.size() > LIMIT);
    }
}
