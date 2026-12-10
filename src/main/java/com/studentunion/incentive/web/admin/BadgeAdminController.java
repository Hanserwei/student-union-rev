package com.studentunion.incentive.web.admin;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.operations.BadgeAdminService;
import com.studentunion.incentive.application.operations.view.AdminBadge;
import com.studentunion.incentive.application.operations.view.IncentiveConfigRevision;
import com.studentunion.incentive.domain.badge.BadgeRevision;
import com.studentunion.incentive.infrastructure.operations.IncentiveConfigReader;
import com.studentunion.incentive.web.admin.config.BadgeSettingsRequest;

/** 四级徽章配置管理。 */
@RestController
@RequestMapping("/api/v1/admin/incentives/badges")
class BadgeAdminController {
    private final BadgeAdminService editor;
    private final IncentiveConfigReader reader;

    BadgeAdminController(BadgeAdminService editor, IncentiveConfigReader reader) {
        this.editor = editor;
        this.reader = reader;
    }

    @GetMapping
    List<AdminBadge> listAdminBadges() { return reader.badges(); }

    @PutMapping("/{code}")
    IncentiveConfigRevision reviseBadgeDefinition(@PathVariable String code,
            @Valid @RequestBody BadgeSettingsRequest request) {
        return editor.revise(code, new BadgeRevision(request.name(), request.description(),
                request.requiredReputation(), request.iconKey(), request.enabled()), request.expectedVersion());
    }
}
