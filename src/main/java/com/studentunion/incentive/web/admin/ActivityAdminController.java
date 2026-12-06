package com.studentunion.incentive.web.admin;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.operations.ActivityAdminService;
import com.studentunion.incentive.application.operations.view.AdminActivity;
import com.studentunion.incentive.application.operations.view.IncentiveConfigRevision;
import com.studentunion.incentive.domain.activity.ActivityPublication;
import com.studentunion.incentive.infrastructure.operations.IncentiveConfigReader;
import com.studentunion.incentive.web.admin.config.ActivitySettingsRequest;
import com.studentunion.incentive.web.admin.config.IncentiveVersionRequest;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.order.OrderRequest;
import com.studentunion.shared.web.PageParameters;
import com.studentunion.shared.web.VersionedReasonRequest;

/** 全站激励活动的运营入口。 */
@RestController
@RequestMapping("/api/v1/admin/incentives/activities")
class ActivityAdminController {
    private final ActivityAdminService editor;
    private final IncentiveConfigReader reader;

    ActivityAdminController(ActivityAdminService editor, IncentiveConfigReader reader) {
        this.editor = editor;
        this.reader = reader;
    }

    @PatchMapping("/order")
    List<IncentiveConfigRevision> reorderAdminActivities(@Valid @RequestBody OrderRequest request) {
        return editor.reorder(request.items());
    }

    @GetMapping
    PageResult<AdminActivity> listAdminActivities(@RequestParam @Nullable ActivityPublication publishStatus,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return reader.activities(publishStatus, PageParameters.of(page, size));
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getAdminActivity")
    AdminActivity detail(@PathVariable UUID id) {
        return reader.activity(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    IncentiveConfigRevision createIncentiveActivity(@Valid @RequestBody ActivitySettingsRequest request) {
        AggregateVersions.requireNew(request.expectedVersion());
        return editor.create(request.content(), request.sortOrder());
    }

    @PutMapping("/{id}")
    IncentiveConfigRevision reviseIncentiveActivity(@PathVariable UUID id, @Valid @RequestBody ActivitySettingsRequest request) {
        return editor.revise(id, IncentiveVersionRequest.required(request.expectedVersion()), request.content(), request.sortOrder());
    }

    @PostMapping("/{id}/publish")
    IncentiveConfigRevision publishIncentiveActivity(@PathVariable UUID id, @Valid @RequestBody IncentiveVersionRequest request) {
        return editor.publish(id, request.expectedVersion());
    }

    @PostMapping("/{id}/archive")
    IncentiveConfigRevision archive(@PathVariable UUID id, @Valid @RequestBody IncentiveVersionRequest request) {
        return editor.archive(id, request.expectedVersion());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminActivity(@PathVariable UUID id, @Valid @RequestBody VersionedReasonRequest request) {
        editor.delete(id, request.expectedVersion(), request.reason());
    }
}
