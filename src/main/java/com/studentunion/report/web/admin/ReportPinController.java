package com.studentunion.report.web.admin;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.report.application.admin.ReportPinResult;
import com.studentunion.report.application.admin.ReportPinService;
import com.studentunion.shared.security.CurrentUserResolver;

@RestController
class ReportPinController {
    private final ReportPinService pins;
    private final CurrentUserResolver actors;

    ReportPinController(ReportPinService pins, CurrentUserResolver actors) {
        this.pins = pins;
        this.actors = actors;
    }

    @PatchMapping("/api/v1/admin/reports/{id}/pin")
    ReportPinResult pin(@PathVariable UUID id, @Valid @RequestBody PinReportRequest request) {
        return pins.pin(id, request.pinned(), request.expectedVersion(), request.cityCode(), actors.resolve());
    }
}
