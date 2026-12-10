package com.studentunion.identity.web;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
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

import com.studentunion.catalog.PublishedListingCardSummary;
import com.studentunion.identity.application.auth.AuthService;
import com.studentunion.identity.application.favorite.FavoriteService;
import com.studentunion.identity.application.password.PasswordMaintenance;
import com.studentunion.identity.application.profile.AccountQueries;
import com.studentunion.identity.application.profile.MyAccount;
import com.studentunion.identity.application.profile.MyInvites;
import com.studentunion.identity.application.session.SessionService;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;
import com.studentunion.shared.web.city.CityContextHolder;

@RestController
@RequestMapping("/api/v1")
class IdentityAccountController {
    private final CurrentUserResolver currentUser;
    private final AuthService auth;
    private final SessionService sessions;
    private final SessionCookies cookies;
    private final AccountQueries accounts;
    private final FavoriteService favorites;
    private final PasswordMaintenance passwords;

    IdentityAccountController(CurrentUserResolver currentUser, AuthService auth, SessionService sessions,
            SessionCookies cookies, AccountQueries accounts, FavoriteService favorites, PasswordMaintenance passwords) {
        this.currentUser = currentUser;
        this.auth = auth;
        this.sessions = sessions;
        this.cookies = cookies;
        this.accounts = accounts;
        this.favorites = favorites;
        this.passwords = passwords;
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        UUID owner = userId();
        cookies.read(request).ifPresent(token -> sessions.revoke(owner, token));
        response.addHeader(HttpHeaders.SET_COOKIE, cookies.expire());
        cookies.clearCsrf(request, response);
    }

    @GetMapping("/me")
    MyAccount me() {
        return accounts.me(userId());
    }

    @Operation(operationId = "changeMyPassword", summary = "修改本人密码并登出其他设备")
    @PostMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@Valid @RequestBody ChangePasswordRequest body, HttpServletRequest request) {
        String token = cookies.read(request).orElseThrow(() -> new BadCredentialsException("当前会话已失效"));
        passwords.change(userId(), token, body.currentPassword(), body.newPassword(), body.confirmNewPassword());
    }

    @PostMapping("/me/telegram/bind")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void bind(@RequestBody Map<String, String> payload) {
        auth.bindTelegram(userId(), payload);
    }

    @GetMapping("/me/invites")
    MyInvites invites(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return accounts.invites(userId(), PageParameters.of(page, size));
    }

    @GetMapping("/me/favorites")
    PageResult<PublishedListingCardSummary> favorites(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return favorites.list(userId(), PageParameters.of(page, size));
    }

    @PutMapping("/me/favorites/{displayCode}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void add(@PathVariable String displayCode) {
        favorites.change(userId(), CityContextHolder.requireCurrentCity(), displayCode, true);
    }

    @DeleteMapping("/me/favorites/{displayCode}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@PathVariable String displayCode) {
        favorites.change(userId(), CityContextHolder.requireCurrentCity(), displayCode, false);
    }

    @GetMapping("/me/favorites/status")
    Set<UUID> status(@RequestParam @Size(max = FavoriteService.MAX_STATUS_IDS) List<UUID> listingIds) {
        return favorites.status(userId(), listingIds);
    }

    private UUID userId() {
        return UUID.fromString(Objects.requireNonNull(currentUser.resolve().principalId()));
    }

}
