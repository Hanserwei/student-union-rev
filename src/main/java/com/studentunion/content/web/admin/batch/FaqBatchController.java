package com.studentunion.content.web.admin.batch;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.content.application.admin.FaqEditor;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.web.batch.BatchReasonRequest;

/** FAQ批量运营入口，各目标沿用单条编辑事务的归属、版本及审计规则。 */
@RestController
@RequestMapping("/api/v1/admin/content/faqs")
class FaqBatchController {
    private final BatchExecutionSupport batches;
    private final FaqEditor faqs;

    FaqBatchController(BatchExecutionSupport batches, FaqEditor faqs) {
        this.batches = batches;
        this.faqs = faqs;
    }

    @PostMapping("/batch-publish")
    @Operation(operationId = "batchPublishAdminFaqs", summary = "批量发布 FAQ")
    BatchOperationResult publish(@Valid @RequestBody BatchContentScopeRequest request) {
        return batches.execute(request.items(), (id, version) ->
                faqs.publish(id, request.cityCode(), version).version());
    }

    @PostMapping("/batch-unpublish")
    @Operation(operationId = "batchUnpublishAdminFaqs", summary = "批量下架 FAQ")
    BatchOperationResult unpublish(@Valid @RequestBody BatchContentScopeRequest request) {
        return batches.execute(request.items(), (id, version) ->
                faqs.unpublish(id, request.cityCode(), version).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminFaqs", summary = "批量删除草稿或已下架 FAQ")
    BatchOperationResult delete(@Valid @RequestBody BatchReasonRequest request) {
        return batches.delete(request.items(), (id, version) ->
                faqs.delete(id, version, request.reason()));
    }
}
