package com.studentunion.content.web.admin.batch;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.content.application.admin.NoticeEditor;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.web.batch.BatchReasonRequest;

/** 通知条批量运营入口，各目标沿用单条编辑事务的归属、版本及审计规则。 */
@RestController
@RequestMapping("/api/v1/admin/content/notices")
class NoticeBatchController {
    private final BatchExecutionSupport batches;
    private final NoticeEditor notices;

    NoticeBatchController(BatchExecutionSupport batches, NoticeEditor notices) {
        this.batches = batches;
        this.notices = notices;
    }

    @PostMapping("/batch-status")
    @Operation(operationId = "batchChangeAdminNoticeStatus", summary = "批量启停通知条")
    BatchOperationResult status(@Valid @RequestBody BatchNoticeStatusRequest request) {
        return batches.execute(request.items(), (id, version) ->
                notices.status(id, request.cityCode(), version, request.enabled()).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminNotices", summary = "批量删除已停用通知条")
    BatchOperationResult delete(@Valid @RequestBody BatchReasonRequest request) {
        return batches.delete(request.items(), (id, version) ->
                notices.delete(id, version, request.reason()));
    }
}
