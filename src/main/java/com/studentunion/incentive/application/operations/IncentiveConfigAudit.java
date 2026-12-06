package com.studentunion.incentive.application.operations;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.studentunion.incentive.application.operations.view.IncentiveConfigRevision;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.order.OrderBatch;
import com.studentunion.shared.order.OrderItem;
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

    /** 整批共享一条审计，并按请求顺序返回实际持久化的版本。 */
    List<IncentiveConfigRevision> reordered(String target, String action, List<OrderItem> items, Map<UUID, Long> versions) {
        audit.record(actors.resolve(), "incentive", action, target, "global", null, null, OrderBatch.auditDetails(items));
        return items.stream().map(item -> new IncentiveConfigRevision(item.id().toString(), versions.get(item.id()))).toList();
    }
}
