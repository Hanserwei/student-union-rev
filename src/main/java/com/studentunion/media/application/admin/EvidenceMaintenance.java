package com.studentunion.media.application.admin;

import java.util.Map;
import java.util.function.BooleanSupplier;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.studentunion.media.application.MediaAudit;
import com.studentunion.media.application.admin.view.EvidencePurgeResult;
import com.studentunion.media.infrastructure.admin.MediaOpsStatsReader;
import com.studentunion.media.processing.EvidenceLifecycle;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.CurrentUser;

/** 人工销毁复用定时清理的资产锁、物理删除及保留期判定。 */
@Service
public class EvidenceMaintenance {
    private final EvidenceLifecycle lifecycle;
    private final MediaOpsStatsReader stats;
    private final TransactionTemplate transactions;
    private final AdminAuditRecorder audit;

    EvidenceMaintenance(EvidenceLifecycle lifecycle, MediaOpsStatsReader stats, TransactionTemplate transactions,
            AdminAuditRecorder audit) {
        this.lifecycle = lifecycle;
        this.stats = stats;
        this.transactions = transactions;
        this.audit = audit;
    }

    /**
     * 每类最多销毁 limit 份，结束后记录本次已提交数量及返回剩余候选提示。
     * 挂起调用方事务，使每份物理删除和数据库标记独立提交；崩溃续跑时无需重做整批。
     * @throws IllegalArgumentException 单类配额超出 1 至 200
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public EvidencePurgeResult purge(int limit, boolean includeOrphans, String reason, CurrentUser actor) {
        if (limit < 1 || limit > 200) {
            throw new IllegalArgumentException("单类清理数量必须为 1 至 200");
        }
        int expired = drain(limit, lifecycle::purgeNext);
        int orphans = includeOrphans ? drain(limit, lifecycle::purgeNextOrphan) : 0;
        // 所有逐条事务已结束。操作审计只记录本次真正提交的数量，独立于每一份文件的事务。
        transactions.executeWithoutResult(
                tx -> audit.record(actor, MediaAudit.MEDIA_MAINTENANCE_PURGE, "global", null, reason,
                        Map.of("purgedExpiredCount", expired, "purgedOrphanCount", orphans)));
        return stats.remainder(expired, orphans);
    }

    private static int drain(int limit, BooleanSupplier purgeOne) {
        int count = 0;
        while (count < limit && purgeOne.getAsBoolean()) {
            count++;
        }
        return count;
    }
}
