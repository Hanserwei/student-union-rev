package com.studentunion.identity.web.profile;

import java.util.Objects;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.identity.application.profile.ProfileMaintenance;
import com.studentunion.shared.security.CurrentUserResolver;

@RestController
@RequestMapping("/api/v1/me")
class MemberProfileController {
    private final CurrentUserResolver currentUser;
    private final ProfileMaintenance profiles;

    MemberProfileController(CurrentUserResolver currentUser, ProfileMaintenance profiles) {
        this.currentUser = currentUser;
        this.profiles = profiles;
    }

    @Operation(operationId = "changeMyDisplayName", summary = "修改本人公开昵称")
    @PatchMapping("/display-name")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeDisplayName(@Valid @RequestBody ChangeDisplayNameRequest request) {
        profiles.changeDisplayName(owner(), request.displayName());
    }

    @Operation(operationId = "useMyTelegramAvatar", summary = "使用当前绑定已验证的 Telegram 头像")
    @PostMapping("/avatar/telegram")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void syncTelegramAvatar() {
        profiles.useTelegramAvatar(owner());
    }

    private UUID owner() {
        return UUID.fromString(Objects.requireNonNull(currentUser.resolve().principalId()));
    }
}
