package com.studentunion.shared.system.web;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.system.resubmission.FailedResubmissionResult;
import com.studentunion.shared.system.IncompletePublicationStatus;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.shared.system.PublicationMetadata;
import com.studentunion.shared.system.PublicationStats;
import com.studentunion.shared.web.PageParameters;

@RestController
@RequestMapping("/api/v1/admin/system/events")
class ModulithEventOpsController {
    private final ModulithEventOpsService operations;

    ModulithEventOpsController(ModulithEventOpsService operations) {
        this.operations = operations;
    }

    @Operation(summary = "未完成事件分页", description = "按发布时间及 UUID 升序，返回投递元数据。")
    @GetMapping("/incomplete")
    PageResult<PublicationMetadata> incompletePublications(@RequestParam(required = false) @Nullable IncompletePublicationStatus status,
            @RequestParam(required = false) @Nullable String eventType, @RequestParam(required = false) @Nullable String listenerId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return operations.incomplete(status, eventType, listenerId, PageParameters.of(page, size));
    }

    @Operation(summary = "事件投递健康统计", description = "等待超时从最近投递起算五分钟，完成量统计最近 24 小时。")
    @GetMapping("/stats")
    PublicationStats publicationStats() {
        return operations.stats();
    }

    @Operation(summary = "重投指定事件", description = "返回框架接受重投后的最新快照，监听器仍可能正在处理。")
    @PostMapping("/{publicationId}/resubmit")
    PublicationMetadata resubmitPublication(@PathVariable UUID publicationId, @Valid @RequestBody EventResubmissionRequest body) {
        return operations.resubmit(publicationId, body.reason());
    }

    @Operation(summary = "批量重投失败事件", description = "按发布时间筛选最早的一百条，分别返回本批匹配数、框架实际接受数及是否还有候选。")
    @PostMapping("/resubmit-failed")
    FailedResubmissionResult resubmitFailedPublications(@Valid @RequestBody FailedResubmissionRequest body) {
        return operations.resubmitFailed(body.olderThanSeconds() == null ? 0 : body.olderThanSeconds(), body.reason());
    }
}
