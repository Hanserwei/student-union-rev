package com.studentunion.identity.web.auth;

import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.identity.application.auth.AuthService;
import com.studentunion.identity.application.auth.SignedIn;
import com.studentunion.identity.application.auth.TelegramSignIn;
import com.studentunion.identity.application.profile.AccountSummary;
import com.studentunion.identity.application.session.ClientContext;
import com.studentunion.identity.application.telegram.TelegramProfile;
import com.studentunion.identity.web.SessionCookies;

@RestController
@RequestMapping("/api/v1/public/auth")
class IdentityAuthController {
    private final AuthService auth;
    private final SessionCookies cookies;

    IdentityAuthController(AuthService auth, SessionCookies cookies) {
        this.auth = auth;
        this.cookies = cookies;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    AccountSummary register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
        return accept(auth.register(body.command(), client(request)), request, response);
    }

    @PostMapping("/login")
    AccountSummary login(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        return accept(auth.login(body.username(), body.password(), client(request)), request, response);
    }

    @PostMapping("/telegram/login")
    TelegramLoginResponse telegram(@RequestBody Map<String, String> payload, HttpServletRequest request,
            HttpServletResponse response) {
        TelegramSignIn result = auth.telegramLogin(payload, client(request));
        if (result.signedIn() != null) {
            return new TelegramLoginResponse("LOGGED_IN", accept(result.signedIn(), request, response), null, null, null);
        }
        TelegramProfile profile = Objects.requireNonNull(result.profile());
        return new TelegramLoginResponse("REGISTRATION_REQUIRED", null, result.pendingToken(), profile.displayName(), profile.avatarUrl());
    }

    private static ClientContext client(HttpServletRequest request) {
        return new ClientContext(request.getRemoteAddr(), request.getHeader(HttpHeaders.USER_AGENT));
    }

    private AccountSummary accept(SignedIn signedIn, HttpServletRequest request, HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookies.issue(signedIn.sessionToken()));
        cookies.clearCsrf(request, response);
        return signedIn.user();
    }
}
