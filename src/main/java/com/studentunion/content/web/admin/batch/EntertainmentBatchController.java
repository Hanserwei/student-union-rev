package com.studentunion.content.web.admin.batch;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.content.application.admin.EntertainmentEditor;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.web.batch.BatchReasonRequest;

/** 娱乐文章批量运营入口，各目标沿用单条编辑事务的归属、版本及审计规则。 */
@RestController
@RequestMapping("/api/v1/admin/content/entertainments")
class EntertainmentBatchController {
    private final BatchExecutionSupport batches;
    private final EntertainmentEditor entertainments;

    EntertainmentBatchController(BatchExecutionSupport batches, EntertainmentEditor entertainments) {
        this.batches = batches;
        this.entertainments = entertainments;
    }

    @PostMapping("/batch-publish")
    @Operation(operationId = "batchPublishAdminEntertainments", summary = "批量发布娱乐文章")
    BatchOperationResult publish(@Valid @RequestBody BatchContentPublishRequest request) {
        return batches.execute(request.items(), (id, version) ->
                entertainments.publish(id, request.cityCode(), version, request.publishedAt()).version());
    }

    @PostMapping("/batch-unpublish")
    @Operation(operationId = "batchUnpublishAdminEntertainments", summary = "批量下架娱乐文章")
    BatchOperationResult unpublish(@Valid @RequestBody BatchContentScopeRequest request) {
        return batches.execute(request.items(), (id, version) ->
                entertainments.unpublish(id, request.cityCode(), version).version());
    }

    @PostMapping("/batch-featured")
    @Operation(operationId = "batchFeatureAdminEntertainments", summary = "批量调整娱乐文章精选状态")
    BatchOperationResult featured(@Valid @RequestBody BatchEntertainmentFeatureRequest request) {
        return batches.execute(request.items(), (id, version) ->
                entertainments.feature(id, version, request.featured()).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminEntertainments", summary = "批量删除草稿或已下架娱乐文章")
    BatchOperationResult delete(@Valid @RequestBody BatchReasonRequest request) {
        return batches.delete(request.items(), (id, version) ->
                entertainments.delete(id, version, request.reason()));
    }
}
