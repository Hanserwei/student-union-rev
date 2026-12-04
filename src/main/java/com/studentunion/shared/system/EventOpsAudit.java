package com.studentunion.shared.system;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.CurrentUser;

/** 重投由框架分段提交，管理端在独立事务中留存已接受的数量，消费者随后仍可能失败。 */
@Service
@Transactional(propagation = Propagation.REQUIRES_NEW)
class EventOpsAudit {
    private final AdminAuditRecorder audit;

    EventOpsAudit(AdminAuditRecorder audit) {
        this.audit = audit;
    }

    void single(CurrentUser admin, UUID id, String reason) {
        audit.record(admin, "system", "MODULITH_EVENT_RESUBMITTED", "EVENT_PUBLICATION", id.toString(), null, reason,
                Map.of("publicationId", id, "resubmittedCount", 1));
    }

    void batch(CurrentUser admin, int accepted, String reason) {
        audit.record(admin, "system", "MODULITH_FAILED_EVENTS_RESUBMITTED", "EVENT_PUBLICATION", "FAILED", null,
                reason, Map.of("resubmittedCount", accepted));
    }
}
