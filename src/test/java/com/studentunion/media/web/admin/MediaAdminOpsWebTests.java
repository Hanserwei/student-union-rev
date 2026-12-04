package com.studentunion.media.web.admin;

import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.media.application.admin.EvidenceMaintenance;
import com.studentunion.media.application.admin.MediaJobRetryService;
import com.studentunion.media.infrastructure.admin.MediaOpsReader;
import com.studentunion.media.infrastructure.admin.MediaOpsStatsReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MediaAdminOpsController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("私有媒体运维接口")
class MediaAdminOpsWebTests {
    private static final String ROOT = "/api/v1/admin/media";
    private static final String RETRY = "/jobs/{jobId}/retry";
    private static final String PURGE = "/maintenance/purge-expired";
    private static final String REASON = "{\"reason\":\"核查积压\"}";
    private static final UUID ID = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @MockitoBean MediaOpsReader reader;
    @MockitoBean MediaOpsStatsReader stats;
    @MockitoBean MediaJobRetryService retries;
    @MockitoBean EvidenceMaintenance maintenance;

    static Stream<Arguments> matrix() {
        return Stream.of("/jobs", RETRY, "/audit-logs", PURGE, "/stats")
                .flatMap(route -> Arrays.stream(ActorRole.values()).map(role -> Arguments.of(route, role)));
    }

    @ParameterizedTest
    @MethodSource("matrix")
    @DisplayName("五个媒体路由仅放行管理员，写入携带服务端签发的 SPA 令牌")
    void authorization(String route, ActorRole role) throws Exception {
        MockHttpServletRequestBuilder request = route.equals(PURGE) || route.equals(RETRY)
                ? token(write(route, REASON)) : get(ROOT + route);
        if (role != ActorRole.GUEST) {
            request.with(user(ID.toString()).roles(role.roleName()));
        }
        int expected = switch (role) {
            case GUEST -> 401;
            case MEMBER, REVIEWER -> 403;
            case ADMIN -> 200;
        };

        mvc.perform(request).andExpect(status().is(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {RETRY, PURGE})
    @DisplayName("两个写入口均拒绝缺少 CSRF 令牌的管理员")
    void rejectsMissingCsrf(String route) throws Exception {
        mvc.perform(admin(write(route, REASON))).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/jobs?status=INVALID", "/jobs?assetId=bad", "/jobs?size=101",
            "/jobs?cityCode=BAD", "/audit-logs?action=DOWNLOAD", "/stats?cityCode=BAD",
            "/audit-logs?from=2026-01-03T00:00:00Z&to=2026-01-01T00:00:00Z"})
    @DisplayName("非法分页、城市、枚举、标识或颠倒时间区间统一返回 400")
    void rejectsQuery(String route) throws Exception {
        mvc.perform(admin(get(ROOT + route))).andExpect(status().isBadRequest());
    }

    static Stream<Arguments> invalidCommands() {
        return Stream.of(Arguments.of(RETRY, "{}"), Arguments.of(RETRY, "{\"reason\":\" \"}"),
                Arguments.of(RETRY, "{\"reason\":\"" + "长".repeat(501) + "\"}"),
                Arguments.of(PURGE, "{\"limit\":0,\"reason\":\"清理\"}"),
                Arguments.of(PURGE, "{\"limit\":201,\"reason\":\"清理\"}"), Arguments.of(PURGE, "{}"));
    }

    @ParameterizedTest
    @MethodSource("invalidCommands")
    @DisplayName("运维原因及每类销毁配额须在允许范围内")
    void rejectsCommand(String route, String body) throws Exception {
        mvc.perform(admin(token(write(route, body)))).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("省略清理配置默认包含孤立上传且每类最多五十份")
    void defaultMaintenance() throws Exception {
        mvc.perform(admin(token(write(PURGE, REASON)))).andExpect(status().isOk());
        verify(maintenance).purge(eq(50), eq(true), eq("核查积压"), any());
    }

    @Test
    @DisplayName("不具备重试资格的任务返回 409 CONFLICT")
    void rejectsRetry() throws Exception {
        when(retries.retry(eq(ID), any(), any())).thenThrow(new ConflictException("任务状态冲突"));

        mvc.perform(admin(token(write(RETRY, REASON))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    private static MockHttpServletRequestBuilder write(String route, String body) {
        return post(ROOT + route, ID).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return request.with(user(ID.toString()).roles(ActorRole.ADMIN.roleName()));
    }

    private MockHttpServletRequestBuilder token(MockHttpServletRequestBuilder request) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return request.cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue());
    }
}
