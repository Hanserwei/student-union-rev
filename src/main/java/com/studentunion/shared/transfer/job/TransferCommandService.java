package com.studentunion.shared.transfer.job;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.audit.AuditTarget;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.error.ServiceUnavailableException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.transfer.TransferProperties;

/** 创建与取消和管理员审计共同提交，只有已提交的任务才能被后台线程领取。 */
@Service
@Transactional
public class TransferCommandService {
    private static final AuditTarget TARGET = new AuditTarget("shared", "DATA_TRANSFER_JOB");
    private static final AuditAction EXPORT = TARGET.action("DATA_EXPORT_SUBMITTED");
    private static final AuditAction IMPORT = TARGET.action("DATA_IMPORT_SUBMITTED");
    private static final AuditAction CANCEL = TARGET.action("DATA_TRANSFER_CANCELLED");
    private final JdbcClient jdbc;
    private final TransferJobRepository jobs;
    private final TransferJobReader reader;
    private final AdminAuditRecorder audit;
    private final CurrentUserResolver actors;
    private final JsonMapper json;
    private final Clock clock;
    private final TransferProperties config;

    TransferCommandService(JdbcClient jdbc, TransferJobRepository jobs, TransferJobReader reader,
            AdminAuditRecorder audit, CurrentUserResolver actors, JsonMapper json, Clock clock,
            TransferProperties config) {
        this.jdbc = jdbc;
        this.jobs = jobs;
        this.reader = reader;
        this.audit = audit;
        this.actors = actors;
        this.json = json;
        this.clock = clock;
        this.config = config;
    }

    /** 按方向串行检查队列余量，防止同时提交的大文件绕过等待配额。配额用尽返回 503。 */
    public TransferJobView submit(TransferTask task, long inputBytes) {
        TransferDirection direction = task.direction();
        jdbc.sql("SELECT pg_advisory_xact_lock(19545, ?)").param(direction == TransferDirection.EXPORT ? 1 : 2)
                .query((rs, n) -> true).single();
        long used = jdbc.sql("""
                SELECT count(*) FROM admin_data_transfer_job WHERE direction = ? AND status IN ('PENDING', 'RUNNING')
                """).param(direction.name()).query(Long.class).single();
        int slots = direction == TransferDirection.EXPORT ? config.exportConcurrency() : config.importConcurrency();
        if (used >= slots + config.queueCapacity())
            throw new ServiceUnavailableException("该方向的任务队列已满，请稍后重试");
        CurrentUser actor = actors.resolve();
        if (!actor.hasRole(ActorRole.ADMIN) || !task.createdBy().toString().equals(actor.principalId()))
            throw new ForbiddenException("任务提交人必须是当前管理员");
        jdbc.sql("""
                INSERT INTO admin_data_transfer_job
                    (id, direction, dataset, format, params_json, created_by, trace_id, created_at, file_size_bytes)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?)
                """).params(task.id(), direction.name(), task.dataset(), task.format().name(),
                json.writeValueAsString(task.params()), task.createdBy(),
                task.traceId(), Timestamp.from(clock.instant()), inputBytes).update();
        audit.record(actor, direction == TransferDirection.EXPORT ? EXPORT : IMPORT, task.id().toString(),
                null, null, Map.of("format", task.format().extension()));
        return reader.detail(task.id());
    }

    /** 按已读版本取消；与正在提交的业务批次使用同一行锁。 */
    public TransferJobView cancel(UUID id, long expectedVersion) {
        TransferJob job = jobs.lock(id).orElseThrow(() -> new ResourceNotFoundException("传输任务不存在"));
        job.cancel(expectedVersion, clock.instant());
        jobs.save(job);
        audit.record(actors.resolve(), CANCEL, id.toString(), null, null, Map.of("version", expectedVersion));
        return reader.detail(id);
    }
}
