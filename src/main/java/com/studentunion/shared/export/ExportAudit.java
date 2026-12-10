package com.studentunion.shared.export;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.audit.AuditTarget;
import com.studentunion.shared.security.CurrentUserResolver;

/** 文件完整生成后，用同一请求的主体和 traceId 独立提交审计，再允许发送下载响应。 */
@Service
class ExportAudit {
    /** 跨台账共用的附件放行动作编码。 */
    static final String ACTION = "ADMIN_CSV_EXPORTED";
    /** 导出操作以台账标识为目标。 */
    private static final String TARGET_TYPE = "CSV_EXPORT";

    private final AdminAuditRecorder audit;
    private final CurrentUserResolver actors;

    ExportAudit(AdminAuditRecorder audit, CurrentUserResolver actors) {
        this.audit = audit;
        this.actors = actors;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void record(String module, String dataset, ExportFormat format, int count) {
        // 沿用历史动作与目标类型，使已有审计筛选同时查到两种附件。
        audit.record(actors.resolve(), new AuditTarget(module, TARGET_TYPE).action(ACTION), dataset, null, null,
                Map.of("format", format.extension(), "exportedCount", count));
    }
}
