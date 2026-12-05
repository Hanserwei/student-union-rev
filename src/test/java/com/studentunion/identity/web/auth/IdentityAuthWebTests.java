package com.studentunion.identity.web.auth;

import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.identity.application.auth.AuthService;
import com.studentunion.identity.application.auth.SignedIn;
import com.studentunion.identity.application.auth.TelegramSignIn;
import com.studentunion.identity.application.profile.AccountSummary;
import com.studentunion.identity.application.session.IdentitySessionProperties;
import com.studentunion.identity.application.session.SessionService;
import com.studentunion.identity.application.telegram.TelegramProfile;
import com.studentunion.identity.web.SessionRequestAuthenticator;
import com.studentunion.identity.web.SessionCookies;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IdentityAuthController.class)
@EnableConfigurationProperties(IdentitySessionProperties.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, SessionCookies.class, SessionRequestAuthenticator.class})
@DisplayName("公开登录与注册")
class IdentityAuthWebTests {
    @Autowired MockMvc mvc;
    @MockitoBean AuthService auth;
    @MockitoBean SessionService sessions;
    private final AccountSummary member = new AccountSummary(UUID.randomUUID(), "demo", "会员甲", null);

    @ParameterizedTest
    @ValueSource(strings = {"different", "short", ""})
    @DisplayName("不一致或无效的确认密码被拒绝")
    void rejectsInvalidRegistration(String confirmation) throws Exception {
        mvc.perform(postJson("register", registration(confirmation)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verifyNoInteractions(auth);
    }

    @Test
    @DisplayName("重复用户名按冲突响应")
    void usernameConflict() throws Exception {
        when(auth.register(any(), any())).thenThrow(new ConflictException("用户名已被使用"));
        mvc.perform(postJson("register", registration("example123")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("注册成功只通过 HttpOnly Cookie 签发会话")
    void issuesCookie() throws Exception {
        when(auth.register(any(), any())).thenReturn(new SignedIn("only-in-cookie", member));
        mvc.perform(postJson("register", registration("example123")))
                .andExpect(status().isCreated())
                .andExpect(cookie().httpOnly("SU_SESSION", true))
                .andExpect(cookie().secure("SU_SESSION", true))
                .andExpect(cookie().path("SU_SESSION", "/"))
                .andExpect(cookie().domain("SU_SESSION", nullValue()))
                .andExpect(cookie().maxAge("SU_SESSION", 7 * 24 * 60 * 60))
                .andExpect(cookie().maxAge(CsrfTestTokens.COOKIE_NAME, 0))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=Lax")))
                .andExpect(jsonPath("$.userId").value(member.userId().toString()))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).doesNotContain("only-in-cookie", "password"));
    }

    @Test
    @DisplayName("口令认证失败使用统一错误码和详情")
    void hidesLoginFailure() throws Exception {
        when(auth.login(any(), any(), any())).thenThrow(new BadCredentialsException("private"));
        mvc.perform(postJson("login", "{\"username\":\"demo\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).doesNotContain("private"));
    }

    @Test
    @DisplayName("已绑定的 Telegram 账号签发会话")
    void telegramLogin() throws Exception {
        when(auth.telegramLogin(any(), any())).thenReturn(new TelegramSignIn(new SignedIn("session", member), null, null));
        mvc.perform(postJson("telegram/login", "{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LOGGED_IN"))
                .andExpect(cookie().httpOnly("SU_SESSION", true));
    }

    @Test
    @DisplayName("未绑定的 Telegram 账号返回一次性注册凭据及展示预览")
    void telegramPending() throws Exception {
        when(auth.telegramLogin(any(), any())).thenReturn(new TelegramSignIn(null, "pending",
                new TelegramProfile("3434", "handle", "演示", null, WebSliceTestConfig.NOW)));
        mvc.perform(postJson("telegram/login", "{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REGISTRATION_REQUIRED"))
                .andExpect(jsonPath("$.displayName").value("演示"))
                .andExpect(jsonPath("$.pendingTelegramToken").value("pending"))
                .andExpect(cookie().doesNotExist("SU_SESSION"));
    }

    @Test
    @DisplayName("失效会话访问公开入口仍可重新登录")
    void stalePublicCookie() throws Exception {
        mvc.perform(get(TestEndpointsController.CITY).cookie(new Cookie("SU_SESSION", "stale")))
                .andExpect(status().isOk());
        verify(sessions).resolve("stale");
    }

    @Test
    @DisplayName("失效会话访问个人资料返回 401")
    void stalePrivateCookie() throws Exception {
        mvc.perform(get("/api/v1/me").cookie(new Cookie("SU_SESSION", "stale")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"register", "login", "telegram/login"})
    @DisplayName("公开认证写操作需要 SPA CSRF")
    void requiresCsrf(String path) throws Exception {
        mvc.perform(post("/api/v1/public/auth/" + path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(auth);
    }

    private MockHttpServletRequestBuilder postJson(String path, String json) throws Exception {
        Cookie token = CsrfTestTokens.issue(mvc);
        return post("/api/v1/public/auth/" + path).cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }
    private static String registration(String confirmation) {
        return """
                {"username":"demo", "password":"example123", "confirmPassword":"%s"}
                """.formatted(confirmation);
    }
}
