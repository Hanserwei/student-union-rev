package com.studentunion.identity.web.admin;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.identity.application.admin.IdentityGovernanceService;
import com.studentunion.identity.infrastructure.admin.AdminIdentityReader;
import com.studentunion.identity.application.password.PasswordMaintenance;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IdentityAdminController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("会员治理管理端")
class IdentityAdminWebTests {
    private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String USERS = "/api/v1/admin/users";
    private static final String USER = USERS + "/" + ID;
    private static final String VERSIONED = """
            {"reason":"账号复核","expectedVersion":0}
            """;
    @Autowired MockMvc mvc;
    @MockitoBean PasswordMaintenance passwords;
    @MockitoBean IdentityGovernanceService writes;
    @MockitoBean AdminIdentityReader reads;

    static Stream<Arguments> routes() {
        return Stream.of(
                Arguments.of(HttpMethod.GET, USERS, "", 200),
                Arguments.of(HttpMethod.GET, USERS + "/stats", "", 200),
                Arguments.of(HttpMethod.GET, USER, "", 200),
                Arguments.of(HttpMethod.POST, USER + "/suspend", VERSIONED, 204),
                Arguments.of(HttpMethod.POST, USER + "/activate", VERSIONED, 204),
                Arguments.of(HttpMethod.POST, USER + "/password/reset",
                        """
                        {"newPassword":"Changed123","expectedVersion":1,"reason":"忘记密码"}
                        """, 200),
                Arguments.of(HttpMethod.POST, USER + "/sessions/revoke-all", "{\"reason\":\"设备复核\"}", 200),
                Arguments.of(HttpMethod.PUT, USER + "/roles",
                        "{\"roles\":[\"MEMBER\"],\"reason\":\"岗位调整\",\"expectedVersion\":0}", 204),
                Arguments.of(HttpMethod.PUT, USER + "/review-cities", "{\"reason\":\"岗位调整\",\"cityCodes\":[]}", 204),
                Arguments.of(HttpMethod.DELETE, USER + "/telegram", VERSIONED, 204),
                Arguments.of(HttpMethod.GET, "/api/v1/admin/referrals", "", 200));
    }

    static Stream<Arguments> matrix() {
        return routes().flatMap(route -> Arrays.stream(ActorRole.values()).map(role -> {
            Object[] args = route.get();
            int expected = switch (role) {
                case ADMIN -> (int) args[3];
                case MEMBER, REVIEWER -> 403;
                case GUEST -> 401;
            };
            return Arguments.of(args[0], args[1], args[2], role, expected);
        }));
    }

    @ParameterizedTest(name = "{3} {0} {1} → {4}")
    @MethodSource("matrix")
    @DisplayName("所有治理路由仅允许管理员，并支持 SPA 双提交令牌")
    void routeSecurity(HttpMethod method, String path, String body, ActorRole role, int expected) throws Exception {
        MockHttpServletRequestBuilder call = request(method, path);
        if (!body.isEmpty()) {
            csrf(call).contentType(MediaType.APPLICATION_JSON).content(body);
        }
        if (role != ActorRole.GUEST) {
            call.with(user(ADMIN.toString()).roles(role.roleName()));
        }

        mvc.perform(call).andExpect(status().is(expected));
    }

    static Stream<Arguments> mutations() {
        return routes().filter(route -> route.get()[0] != HttpMethod.GET)
                .map(route -> Arguments.of(route.get()[0], route.get()[1], route.get()[2]));
    }

    @ParameterizedTest
    @MethodSource("mutations")
    @DisplayName("管理员的每种变更都拒绝缺少 CSRF 的请求")
    void requiresCsrf(HttpMethod method, String path, String body) throws Exception {
        mvc.perform(request(method, path).with(user(ADMIN.toString()).roles(ActorRole.ADMIN.roleName()))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("城市筛选按照显式参数传给账号读模型")
    void filtersByReviewCity() throws Exception {
        mvc.perform(request(HttpMethod.GET, USERS).param("reviewCityCode", "cq")
                        .with(user(ADMIN.toString()).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isOk());

        verify(reads).users(null, null, null, null, new CityCode("cq"), PageQuery.of(0));
    }

    @Test
    @DisplayName("停用账号必须提交当前版本")
    void validatesVersion() throws Exception {
        mvc.perform(csrf(request(HttpMethod.POST, USER + "/suspend"))
                        .with(user(ADMIN.toString()).roles(ActorRole.ADMIN.roleName()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"账号复核\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("会员治理并发冲突映射为统一 409")
    void staleVersion() throws Exception {
        CurrentUser actor = new CurrentUser(ADMIN.toString(), Set.of(ActorRole.ADMIN));
        doThrow(new ConflictException("版本过时")).when(writes).suspend(ID, 0L, "账号复核", actor);

        mvc.perform(csrf(request(HttpMethod.POST, USER + "/suspend"))
                        .with(user(ADMIN.toString()).roles(ActorRole.ADMIN.roleName()))
                        .contentType(MediaType.APPLICATION_JSON).content(VERSIONED))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    private MockHttpServletRequestBuilder csrf(MockHttpServletRequestBuilder request) throws Exception {
        Cookie cookie = CsrfTestTokens.issue(mvc);
        return request.cookie(cookie).header(CsrfTestTokens.HEADER_NAME, cookie.getValue());
    }
}
