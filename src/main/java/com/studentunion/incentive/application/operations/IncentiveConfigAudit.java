package com.studentunion.incentive.application.operations;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.studentunion.incentive.application.operations.view.IncentiveConfigRevision;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.security.CurrentUserResolver;

/** 配置无城市归属；仅在配置成功保存后追加后台操作的版本回执。 */
@Component
class IncentiveConfigAudit {
    private final AdminAuditRecorder audit;
    private final CurrentUserResolver actors;

    IncentiveConfigAudit(AdminAuditRecorder audit, CurrentUserResolver actors) {
        this.audit = audit;
        this.actors = actors;
    }

    IncentiveConfigRevision record(String target, String action, String id, long version, Map<String, ?> attributes) {
        audit.record(actors.resolve(), "incentive", action, target, id, null, null, attributes);
        return new IncentiveConfigRevision(id, version);
    }

    void recordDeletion(String target, UUID id, String reason, Map<String, ?> snapshot) {
        audit.record(actors.resolve(), "incentive", target + "_DELETED", target, id.toString(), null, reason, snapshot);
    }
}
