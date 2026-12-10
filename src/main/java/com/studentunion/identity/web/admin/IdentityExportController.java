package com.studentunion.identity.web.admin;

import java.io.IOException;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.identity.application.IdentityAudit;
import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.identity.domain.referral.ReferralStatus;
import com.studentunion.identity.infrastructure.admin.AdminIdentityReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.export.AdminExportResponses;

@RestController
class IdentityExportController {
    private final AdminIdentityReader reads;
    private final AdminExportResponses exports;

    IdentityExportController(AdminIdentityReader reads, AdminExportResponses exports) {
        this.reads = reads;
        this.exports = exports;
    }

    @GetMapping(value = "/api/v1/admin/users/export", produces = {AdminExportResponses.CSV, AdminExportResponses.XLSX})
    @Operation(summary = "导出会员治理摘要")
    void exportAdminUsers(@RequestParam @Nullable String q, @RequestParam @Nullable AccountStatus status,
            @RequestParam @Nullable ActorRole role, @RequestParam @Nullable Boolean telegramBound,
            @RequestParam @Nullable String reviewCityCode, @RequestParam(defaultValue = "csv") String format,
            HttpServletResponse response) throws IOException {
        CityCode city = reviewCityCode == null ? null : new CityCode(reviewCityCode);
        exports.send(response, IdentityAudit.MODULE, "users", format,
                limit -> reads.exportUsers(q, status, role, telegramBound, city, limit));
    }

    @GetMapping(value = "/api/v1/admin/referrals/export", produces = {AdminExportResponses.CSV,
            AdminExportResponses.XLSX})
    @Operation(summary = "导出邀请台账")
    void exportAdminReferrals(@RequestParam @Nullable UUID inviterUserId, @RequestParam @Nullable UUID inviteeUserId,
            @RequestParam @Nullable ReferralStatus status, @RequestParam @Nullable String q,
            @RequestParam(defaultValue = "csv") String format, HttpServletResponse response) throws IOException {
        exports.send(response, IdentityAudit.MODULE, "referrals", format,
                limit -> reads.exportReferrals(inviterUserId, inviteeUserId, status, q, limit));
    }
}
