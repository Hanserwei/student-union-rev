package com.studentunion.shared.export;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.security.CurrentUserResolver;

/** 文件完整生成后，用同一请求的主体和 traceId 独立提交审计，再允许发送下载响应。 */
@Service
class CsvExportAudit {
    private final AdminAuditRecorder audit;
    private final CurrentUserResolver actors;

    CsvExportAudit(AdminAuditRecorder audit, CurrentUserResolver actors) {
        this.audit = audit;
        this.actors = actors;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void record(String module, String dataset, int count) {
        audit.record(actors.resolve(), module, "ADMIN_CSV_EXPORTED", "CSV_EXPORT", dataset, null, null,
                Map.of("exportedCount", count));
    }
}
