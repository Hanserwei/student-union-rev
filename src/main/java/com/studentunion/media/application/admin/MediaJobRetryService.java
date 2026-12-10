package com.studentunion.media.application.admin;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.media.application.MediaAudit;
import com.studentunion.media.application.admin.view.MediaJobStatus;
import com.studentunion.media.application.admin.view.MediaJobSummary;
import com.studentunion.media.infrastructure.MediaProcessingQueue;
import com.studentunion.media.infrastructure.admin.MediaOpsReader;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 失败任务、关联资产和管理员重试审计在同一事务内变更。 */
@Service
public class MediaJobRetryService {
    private final MediaOpsReader reader;
    private final MediaProcessingQueue queue;
    private final AdminAuditRecorder audit;
    private final Clock clock;

    MediaJobRetryService(MediaOpsReader reader, MediaProcessingQueue queue, AdminAuditRecorder audit, Clock clock) {
        this.reader = reader;
        this.queue = queue;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * 持锁核验资产仍在保留期内，再向原任务恢复完整的尝试配额。
     * @throws ResourceNotFoundException 任务不存在
     * @throws ConflictException 任务尚未失败、资产到期或已销毁
     */
    @Transactional
    public MediaJobSummary retry(UUID jobId, String reason, CurrentUser actor) {
        MediaJobSummary job = reader.lockJob(jobId);
        Instant now = clock.instant();
        if (job.status() != MediaJobStatus.FAILED || job.purgedAt() != null
                || !now.isBefore(job.retentionExpiresAt())) {
            throw new ConflictException("仅可重试仍在保留期内且尚未销毁的失败任务");
        }
        queue.requeue(job.jobId(), job.assetId(), now);
        audit.record(actor, MediaAudit.MEDIA_JOB_RETRIED, jobId.toString(),
                new CityCode(job.cityCode()), reason, Map.of("jobId", jobId, "jobStatus", MediaJobStatus.PENDING));
        return reader.job(jobId);
    }
}
