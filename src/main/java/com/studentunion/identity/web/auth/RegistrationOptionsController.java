package com.studentunion.identity.web.auth;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.identity.application.auth.RegistrationChallenge;

/** 注册表单在取得 CSRF Cookie 时也可从此端点读取挑战配置。 */
@RestController
class RegistrationOptionsController {
    private final RegistrationChallenge challenge;

    RegistrationOptionsController(RegistrationChallenge challenge) {
        this.challenge = challenge;
    }

    @GetMapping("/api/v1/public/auth/registration-challenge")
    RegistrationChallenge registrationChallenge() {
        return challenge;
    }
}
