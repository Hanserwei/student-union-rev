package com.studentunion.incentive.web.admin;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.operations.TaskAdminService;
import com.studentunion.incentive.application.operations.view.AdminTask;
import com.studentunion.incentive.application.operations.view.IncentiveConfigRevision;
import com.studentunion.incentive.infrastructure.operations.IncentiveConfigReader;
import com.studentunion.incentive.web.admin.config.IncentiveVersionRequest;
import com.studentunion.incentive.web.admin.config.TaskSettingsRequest;
import com.studentunion.incentive.web.admin.config.TaskStatusRequest;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.order.OrderRequest;
import com.studentunion.shared.web.VersionedReasonRequest;

/** 任务规则及启停配置的管理端入口。 */
@RestController
@RequestMapping("/api/v1/admin/incentives/tasks")
class TaskAdminController {
    private final TaskAdminService editor;
    private final IncentiveConfigReader reader;

    TaskAdminController(TaskAdminService editor, IncentiveConfigReader reader) {
        this.editor = editor;
        this.reader = reader;
    }

    @PatchMapping("/order")
    List<IncentiveConfigRevision> reorderAdminTasks(@Valid @RequestBody OrderRequest request) {
        return editor.reorder(request.items());
    }

    @GetMapping
    List<AdminTask> listAdminTasks() { return reader.tasks(); }

    @GetMapping("/{id}")
    @Operation(operationId = "getAdminTask")
    AdminTask detail(@PathVariable UUID id) {
        return reader.task(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    IncentiveConfigRevision createIncentiveTask(@Valid @RequestBody TaskSettingsRequest request) {
        AggregateVersions.requireNew(request.expectedVersion());
        return editor.create(request.settings());
    }

    @PutMapping("/{id}")
    IncentiveConfigRevision reviseIncentiveTask(@PathVariable UUID id, @Valid @RequestBody TaskSettingsRequest request) {
        return editor.revise(id, IncentiveVersionRequest.required(request.expectedVersion()), request.settings());
    }

    @PatchMapping("/{id}/status")
    IncentiveConfigRevision setIncentiveTaskStatus(@PathVariable UUID id, @Valid @RequestBody TaskStatusRequest request) {
        return editor.status(id, request.expectedVersion(), request.enabled());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminTask(@PathVariable UUID id, @Valid @RequestBody VersionedReasonRequest request) {
        editor.delete(id, request.expectedVersion(), request.reason());
    }
}
