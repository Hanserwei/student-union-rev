package com.studentunion.identity.web.admin;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.identity.application.admin.IdentityGovernanceService;
import com.studentunion.identity.application.admin.view.AdminReferralEntry;
import com.studentunion.identity.application.admin.view.AdminUserDetail;
import com.studentunion.identity.application.admin.view.AdminUserStats;
import com.studentunion.identity.application.admin.view.AdminUserSummary;
import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.identity.domain.referral.ReferralStatus;
import com.studentunion.identity.infrastructure.admin.AdminIdentityReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.identity.application.password.PasswordMaintenance;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;

/** 管理端路由统一要求 ADMIN；操作者从登录会话解析，目标账号只由路径决定。 */
@RestController
@RequestMapping("/api/v1/admin")
class IdentityAdminController {
    private final AdminIdentityReader reads;
    private final IdentityGovernanceService writes;
    private final CurrentUserResolver actors;
    private final PasswordMaintenance passwords;

    IdentityAdminController(AdminIdentityReader reads, IdentityGovernanceService writes, CurrentUserResolver actors,
            PasswordMaintenance passwords) {
        this.passwords = passwords;
        this.reads = reads;
        this.writes = writes;
        this.actors = actors;
    }

    @GetMapping("/users")
    PageResult<AdminUserSummary> users(@RequestParam(required = false) @Nullable String q,
            @RequestParam(required = false) @Nullable AccountStatus status,
            @RequestParam(required = false) @Nullable ActorRole role,
            @RequestParam(required = false) @Nullable Boolean telegramBound,
            @RequestParam(required = false) @Nullable String reviewCityCode,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        CityCode city = reviewCityCode == null ? null : new CityCode(reviewCityCode);
        return reads.users(q, status, role, telegramBound, city, PageParameters.of(page, size));
    }

    @GetMapping("/users/{userId}")
    AdminUserDetail user(@PathVariable UUID userId) {
        return reads.detail(userId);
    }

    @GetMapping("/users/stats")
    AdminUserStats adminUserStats() {
        return reads.stats();
    }

    @PostMapping("/users/{userId}/suspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void suspend(@PathVariable UUID userId, @Valid @RequestBody VersionedGovernanceReason request) {
        writes.suspend(userId, request.expectedVersion(), request.reason(), actors.resolve());
    }

    @PostMapping("/users/{userId}/activate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void activateUser(@PathVariable UUID userId, @Valid @RequestBody VersionedGovernanceReason request) {
        writes.activate(userId, request.expectedVersion(), request.reason(), actors.resolve());
    }

    @Operation(operationId = "resetUserPassword", summary = "重置目标账号密码并吊销全部设备会话")
    @PostMapping("/users/{userId}/password/reset")
    RevokedSessions resetPassword(@PathVariable UUID userId, @Valid @RequestBody ResetPasswordRequest request) {
        return new RevokedSessions(passwords.reset(userId, request.newPassword(), request.expectedVersion(),
                request.reason(), actors.resolve()));
    }

    @PostMapping("/users/{userId}/sessions/revoke-all")
    RevokedSessions revokeSessions(@PathVariable UUID userId, @Valid @RequestBody GovernanceReason request) {
        return new RevokedSessions(writes.revokeSessions(userId, request.reason(), actors.resolve()));
    }

    @PutMapping("/users/{userId}/roles")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void roles(@PathVariable UUID userId, @Valid @RequestBody RoleReplacement request) {
        writes.replaceRoles(userId, request.roles(), request.expectedVersion(), request.reason(), actors.resolve());
    }

    @PutMapping("/users/{userId}/review-cities")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reviewCities(@PathVariable UUID userId, @Valid @RequestBody ReviewCityReplacement request) {
        Set<CityCode> cities = request.cityCodes().stream().map(CityCode::new).collect(Collectors.toUnmodifiableSet());
        writes.replaceCities(userId, cities, request.reason(), actors.resolve());
    }

    @DeleteMapping("/users/{userId}/telegram")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unbindTelegram(@PathVariable UUID userId, @Valid @RequestBody VersionedGovernanceReason request) {
        writes.unbindTelegram(userId, request.expectedVersion(), request.reason(), actors.resolve());
    }

    @GetMapping("/referrals")
    PageResult<AdminReferralEntry> referrals(@RequestParam(required = false) @Nullable UUID inviterUserId,
            @RequestParam(required = false) @Nullable UUID inviteeUserId,
            @RequestParam(required = false) @Nullable ReferralStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return reads.referrals(inviterUserId, inviteeUserId, status, PageParameters.of(page, size));
    }
}
