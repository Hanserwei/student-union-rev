package com.studentunion.catalog.web.admin.tag;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.application.admin.tag.TagAdministration;
import com.studentunion.catalog.domain.tag.TagStatusChange;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.BatchOperationResult;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.batch.BatchReasonRequest;

/** 标签字典面向全站。创建以请求编码标识回执，既有标签以 UUID 和已读版本定位。 */
@RestController
@RequestMapping("/api/v1/admin/tags")
class TagBatchController {
    private final BatchExecutionSupport batches;
    private final TagAdministration tags;
    private final CurrentUserResolver actors;

    TagBatchController(BatchExecutionSupport batches, TagAdministration tags, CurrentUserResolver actors) {
        this.batches = batches;
        this.tags = tags;
        this.actors = actors;
    }

    @PostMapping("/batch-create")
    @Operation(operationId = "batchCreateAdminTags", summary = "向同一分组批量追加标签")
    BatchOperationResult create(@Valid @RequestBody TagBatchCreateRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.create(request.items(), TagBatchCreateItem::code,
                item -> tags.createTag(item.fields(request.groupId()), actor).version());
    }

    @PostMapping("/batch-status")
    @Operation(operationId = "batchChangeAdminTagStatus", summary = "批量启停标签或修改快捷筛选标志")
    BatchOperationResult status(@Valid @RequestBody TagBatchStatusRequest request) {
        var change = new TagStatusChange(request.enabled(), request.quickFilter());
        CurrentUser actor = actors.resolve();
        return batches.execute(request.items(), (id, version) -> tags.changeStatus(id, version, change, actor).version());
    }

    @PostMapping("/batch-delete")
    @Operation(operationId = "batchDeleteAdminTags", summary = "批量删除无档案及专区引用的标签")
    BatchOperationResult delete(@Valid @RequestBody BatchReasonRequest request) {
        CurrentUser actor = actors.resolve();
        return batches.delete(request.items(), (id, version) -> tags.deleteTag(id, version, request.reason(), actor));
    }
}
