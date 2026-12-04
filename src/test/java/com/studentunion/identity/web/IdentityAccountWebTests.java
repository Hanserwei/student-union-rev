package com.studentunion.identity.web;

import java.util.List;
import java.util.Set;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.identity.application.auth.AuthService;
import com.studentunion.identity.application.favorite.FavoriteService;
import com.studentunion.identity.application.profile.AccountQueries;
import com.studentunion.identity.application.profile.MyAccount;
import com.studentunion.identity.application.profile.MyInvites;
import com.studentunion.identity.application.profile.TelegramBindingView;
import com.studentunion.identity.application.session.IdentitySessionProperties;
import com.studentunion.identity.application.session.SessionService;
import com.studentunion.identity.application.password.PasswordMaintenance;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IdentityAccountController.class)
@EnableConfigurationProperties(IdentitySessionProperties.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, SessionCookies.class, CurrentUserResolver.class})
@DisplayName("个人资料、邀请与收藏")
class IdentityAccountWebTests {
    @Autowired MockMvc mvc;
    @MockitoBean PasswordMaintenance passwords;
    @MockitoBean AccountQueries accounts;
    @MockitoBean AuthService auth;
    @MockitoBean FavoriteService favorites;
    @MockitoBean SessionService sessions;
    private static final String PASSWORD_BODY = """
            {"currentPassword":"Current123","newPassword":"Changed123","confirmNewPassword":"Changed123"}
            """;
    private final UUID owner = UUID.randomUUID();
    private final UUID listing = UUID.randomUUID();

    @ParameterizedTest
    @ValueSource(strings = {"/me", "/me/invites", "/me/favorites", "/me/favorites/status"})
    @DisplayName("个人查询拒绝游客")
    void guestCannotRead(String path) throws Exception {
        mvc.perform(get("/api/v1" + path))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"put", "delete", "bind", "logout", "password"})
    @DisplayName("带有效 CSRF 的游客仍不能写入账号资源")
    void guestCannotWrite(String action) throws Exception {
        Cookie token = CsrfTestTokens.issue(mvc);
        MockHttpServletRequestBuilder request = switch (action) {
            case "put" -> put("/api/v1/me/favorites/CD");
            case "delete" -> delete("/api/v1/me/favorites/CD");
            case "bind" -> post("/api/v1/me/telegram/bind");
            case "password" -> post("/api/v1/me/password");
            default -> post("/api/v1/auth/logout");
        };
        mvc.perform(request.cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("个人中心返回绑定状态与计数")
    void me() throws Exception {
        when(accounts.me(owner)).thenReturn(new MyAccount(owner, "member", "会员", null, Set.of(ActorRole.MEMBER),
                "INVITE", new TelegramBindingView(false, null, null, null, null), 2));
        mvc.perform(member(get("/api/v1/me")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.favoriteCount").value(2))
                .andExpect(jsonPath("$.telegram.bound").value(false));
    }

    @Test
    @DisplayName("邀请页返回个人邀请码与脱敏分页")
    void invites() throws Exception {
        when(accounts.invites(eq(owner), any())).thenReturn(new MyInvites("INVITE", 0, 0,
                new PageResult<>(List.of(), PageQuery.of(0), 0)));
        mvc.perform(member(get("/api/v1/me/invites")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inviteCode").value("INVITE"))
                .andExpect(jsonPath("$.records.items").isArray());
    }

    @Test
    @DisplayName("当前会员可以提交 Telegram 绑定")
    void bindTelegram() throws Exception {
        mvc.perform(write(post("/api/v1/me/telegram/bind")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNoContent());
        verify(auth).bindTelegram(eq(owner), any());
    }

    @Test
    @DisplayName("本人改密须使用当前会话与 SPA CSRF")
    void changesPassword() throws Exception {
        mvc.perform(write(post("/api/v1/me/password")).cookie(new Cookie("SU_SESSION", "current"))
                        .contentType(MediaType.APPLICATION_JSON).content(PASSWORD_BODY))
                .andExpect(status().isNoContent());

        verify(passwords).change(owner, "current", "Current123", "Changed123", "Changed123");
    }

    @Test
    @DisplayName("本人改密时旧密码错误以业务错误响应，前端可保持登录")
    void rejectsWrongCurrentPassword() throws Exception {
        doThrow(new BusinessException("当前密码不正确")).when(passwords)
                .change(owner, "current", "Current123", "Changed123", "Changed123");

        mvc.perform(write(post("/api/v1/me/password")).cookie(new Cookie("SU_SESSION", "current"))
                        .contentType(MediaType.APPLICATION_JSON).content(PASSWORD_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BUSINESS_ERROR"));
    }

    @Test
    @DisplayName("已登录设备缺少 CSRF 时不能改密")
    void requiresPasswordCsrf() throws Exception {
        mvc.perform(member(post("/api/v1/me/password")).contentType(MediaType.APPLICATION_JSON).content(PASSWORD_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("收藏仍为空时返回标准分页")
    void favorites() throws Exception {
        when(favorites.list(eq(owner), any())).thenReturn(new PageResult<>(List.of(), PageQuery.of(0), 0));
        mvc.perform(member(get("/api/v1/me/favorites")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true,false})
    @DisplayName("收藏写操作同时使用认证主体和请求城市")
    void writesFavorite(boolean add) throws Exception {
        String path = "/api/v1/me/favorites/CD-101";
        mvc.perform(write(add ? put(path) : delete(path)).header("X-City-Code", "cd"))
                .andExpect(status().isNoContent());
        verify(favorites).change(owner, new CityCode("cd"), "CD-101", add);
    }

    @Test
    @DisplayName("收藏状态按当前会员及给定档案 ID 查询")
    void statusSet() throws Exception {
        when(favorites.status(owner, List.of(listing))).thenReturn(Set.of(listing));
        mvc.perform(member(get("/api/v1/me/favorites/status")).param("listingIds", listing.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value(listing.toString()));
    }

    @Test
    @DisplayName("登出后吊销当前会话并清理浏览器 Cookie")
    void logout() throws Exception {
        mvc.perform(write(post("/api/v1/auth/logout")).cookie(new Cookie("SU_SESSION", "raw")))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge("SU_SESSION", 0));
        verify(sessions).revoke(owner, "raw");
    }

    @Test
    @DisplayName("收藏状态拒绝超过 100 个输入 ID，重复项也计入上限")
    void boundsStatusQuery() throws Exception {
        String[] tooMany = java.util.Collections.nCopies(101, listing.toString()).toArray(String[]::new);
        mvc.perform(member(get("/api/v1/me/favorites/status")).param("listingIds", tooMany))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private MockHttpServletRequestBuilder member(MockHttpServletRequestBuilder request) {
        return request.with(user(owner.toString()).roles(ActorRole.MEMBER.roleName()));
    }

    private MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder request) throws Exception {
        Cookie token = CsrfTestTokens.issue(mvc);
        return member(request).cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue());
    }
}
