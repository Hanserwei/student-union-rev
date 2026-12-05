package com.studentunion.shared.security;

import java.util.List;
import java.util.Optional;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.CsrfTestTokens.COOKIE_NAME;
import static com.studentunion.shared.web.testsupport.CsrfTestTokens.HEADER_NAME;
import static com.studentunion.shared.web.testsupport.ProblemAssertions.expectProblem;
import static com.studentunion.shared.web.testsupport.TestEndpointsController.CITY;
import static com.studentunion.shared.web.testsupport.TestEndpointsController.VALIDATION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TestEndpointsController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class})
@ActiveProfiles("test")
@DisplayName("HTTP 路由认证、授权与 CSRF 策略")
class SecurityBaselineWebTests {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    RequestAuthenticator authentication;

    @Nested
    @DisplayName("路由认证")
    class RouteAuthentication {

        @ParameterizedTest
        @ValueSource(strings = {"/api/v1/test", "/api/v1/admin/test", "/api/v1/review/test"})
        @DisplayName("匿名访问受保护路由返回 HTTP 401 且不会重定向")
        void requiresAuthentication(String path) throws Exception {
            expectProblem(mvc, get(path), HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED)
                    .andExpect(header().doesNotExist("Location"));
        }
    }

    @Nested
    @DisplayName("角色路由授权")
    class RoleAuthorization {

        @ParameterizedTest
        @CsvSource({
                "MEMBER, /api/v1/test",
                "REVIEWER, /api/v1/test",
                "ADMIN, /api/v1/test",
                "ADMIN, /api/v1/admin/test",
                "REVIEWER, /api/v1/review/test",
                "ADMIN, /api/v1/review/test"
        })
        @DisplayName("符合路由授权规则的认证角色可以访问")
        void permitsAuthorizedRole(ActorRole role, String path) throws Exception {
            mvc.perform(get(path).with(user("principal").roles(role.roleName())))
                    .andExpect(status().isOk());
        }

        @ParameterizedTest
        @CsvSource({
                "MEMBER, /api/v1/admin/test",
                "REVIEWER, /api/v1/admin/test",
                "MEMBER, /api/v1/review/test"
        })
        @DisplayName("角色不足时返回 HTTP 403")
        void deniesInsufficientRole(ActorRole role, String path) throws Exception {
            expectProblem(mvc, get(path).with(user("principal").roles(role.roleName())),
                    HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN);
        }
    }

    @Nested
    @DisplayName("方法级授权")
    class MethodSecurity {

        @Test
        @DisplayName("公开路径上的方法级管理权限拒绝普通会员")
        void deniesMember() throws Exception {
            expectProblem(mvc, get("/api/v1/public/test/method-security")
                            .with(user("member").roles(ActorRole.MEMBER.roleName())),
                    HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN);
        }

        @Test
        @DisplayName("方法级管理权限允许管理员")
        void permitsAdmin() throws Exception {
            mvc.perform(get("/api/v1/public/test/method-security")
                            .with(user("admin").roles(ActorRole.ADMIN.roleName())))
                    .andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("开发文档访问边界")
    class DevelopmentDocs {

        @Test
        @DisplayName("非 dev 环境匿名访问 OpenAPI 文档被拒绝")
        void blocksAnonymousApiDocs() throws Exception {
            expectProblem(mvc, get("/v3/api-docs"), HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED);
        }

        @Test
        @DisplayName("非 dev 环境已认证管理员也无法访问 OpenAPI 文档")
        void blocksAuthenticatedApiDocs() throws Exception {
            expectProblem(mvc, get("/v3/api-docs").with(user("admin").roles(ActorRole.ADMIN.roleName())),
                    HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN);
        }
    }

    @Nested
    @ActiveProfiles(value = {"dev", "prod"}, inheritProfiles = false)
    @DisplayName("生产 Profile 优先")
    class ProductionOverridesDevelopment {

        @Test
        @DisplayName("同时启用 dev 和 prod 时仍屏蔽 OpenAPI 文档")
        void blocksApiDocsInProduction() throws Exception {
            expectProblem(mvc, get("/v3/api-docs"), HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED);
        }
    }

    @Nested
    @DisplayName("服务端认证接入")
    class RequestAuthentication {

        @Test
        @DisplayName("认证端口返回已验证管理员时允许访问且不创建会话")
        void acceptsVerifiedAuthentication() throws Exception {
            Authentication principal = UsernamePasswordAuthenticationToken.authenticated("admin", null,
                    List.of(new SimpleGrantedAuthority(ActorRole.ADMIN.authority())));
            given(authentication.authenticate(any(HttpServletRequest.class))).willReturn(Optional.of(principal));

            mvc.perform(get("/api/v1/admin/test"))
                    .andExpect(status().isOk())
                    .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
        }

        @Test
        @DisplayName("凭据校验失败时统一返回认证错误并屏蔽内部细节")
        void hidesCredentialErrors() throws Exception {
            given(authentication.authenticate(any(HttpServletRequest.class)))
                    .willThrow(new BadCredentialsException("private credential details"));

            expectProblem(mvc, get("/api/v1/admin/test"), HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED)
                    .andExpect(content().string(not(containsString("private credential details"))));
        }

        @Test
        @DisplayName("认证端口返回未验证的主体时拒绝访问")
        void rejectsUnverifiedAuthentication() throws Exception {
            Authentication principal = UsernamePasswordAuthenticationToken.unauthenticated("admin", null);
            given(authentication.authenticate(any(HttpServletRequest.class))).willReturn(Optional.of(principal));

            expectProblem(mvc, get("/api/v1/admin/test"), HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED);
        }
    }

    @Nested
    @DisplayName("无状态 Cookie CSRF 防护")
    class CsrfProtection {

        @Test
        @DisplayName("匿名 GET 签发可由浏览器读取的 CSRF Cookie 且不创建 HttpSession")
        void issuesCsrfCookieWithoutSession() throws Exception {
            mvc.perform(get(CITY))
                    .andExpect(status().isOk())
                    .andExpect(cookie().exists(COOKIE_NAME))
                    .andExpect(cookie().httpOnly(COOKIE_NAME, false))
                    .andExpect(cookie().path(COOKIE_NAME, "/"))
                    .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
        }

        @Test
        @DisplayName("写请求同时回传签发的 Cookie 和正确请求头时通过校验")
        void acceptsMatchingCookieAndHeader() throws Exception {
            Cookie token = CsrfTestTokens.issue(mvc);

            mvc.perform(post(VALIDATION).cookie(token).header(HEADER_NAME, token.getValue())
                            .contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"ok\"}"))
                    .andExpect(status().isOk())
                    .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
        }

        @Test
        @DisplayName("未提供 CSRF Token 的写请求返回统一 HTTP 403 且不创建会话")
        void rejectsMissingCsrfToken() throws Exception {
            expectProblem(mvc, post(VALIDATION).contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"ok\"}"),
                    HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN)
                    .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());
        }

        @Test
        @DisplayName("只有 Cookie 而缺少回传请求头的写请求被拒绝")
        void rejectsCookieWithoutHeader() throws Exception {
            Cookie token = CsrfTestTokens.issue(mvc);

            expectProblem(mvc, post(VALIDATION).cookie(token)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"ok\"}"),
                    HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN);
        }

        @Test
        @DisplayName("CSRF Cookie 与请求头不一致时拒绝写请求")
        void rejectsMismatchedToken() throws Exception {
            Cookie token = CsrfTestTokens.issue(mvc);

            expectProblem(mvc, post(VALIDATION).cookie(token).header(HEADER_NAME, "invalid-token")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"ok\"}"),
                    HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN);
        }
    }
}
