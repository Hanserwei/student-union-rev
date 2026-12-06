package com.studentunion.incentive.web.admin;

import java.util.Arrays;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.incentive.application.operations.ActivityAdminService;
import com.studentunion.incentive.application.operations.BadgeAdminService;
import com.studentunion.incentive.application.operations.TaskAdminService;
import com.studentunion.incentive.application.ranking.RankingAdminService;
import com.studentunion.incentive.infrastructure.operations.IncentiveConfigReader;
import com.studentunion.incentive.infrastructure.operations.IncentiveStatsReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({ActivityAdminController.class, TaskAdminController.class, BadgeAdminController.class,
        RankingAdminController.class, IncentiveStatsController.class})
@Import({WebSliceTestConfig.class, TestEndpointsController.class})
@DisplayName("激励运营管理端 HTTP 契约")
class IncentiveAdminWebTests {
    private static final UUID ID = UUID.randomUUID();
    private static final String VERSION = "{\"expectedVersion\":0}";
    private static final String DELETE_REASON = "{\"expectedVersion\":0,\"reason\":\"重复配置\"}";
    private static final String ACTIVITY = """
            {"title":"春季活动","summary":"摘要","body":"规则","startsAt":"2026-01-01T00:00:00Z",
             "endsAt":"2026-02-01T00:00:00Z","expectedVersion":0}
            """;
    private static final String TASK = """
            {"code":"DAILY","title":"签到","description":"每日签到","targetValue":1,"expectedVersion":0}
            """;
    private static final String BADGE = """
            {"name":"贡献者","description":"参与活动","requiredReputation":7,"iconKey":"star","enabled":true,"expectedVersion":0}
            """;
    @Autowired MockMvc mvc;
    @MockitoBean ActivityAdminService activities;
    @MockitoBean TaskAdminService tasks;
    @MockitoBean BadgeAdminService badges;
    @MockitoBean RankingAdminService rankings;
    @MockitoBean IncentiveConfigReader reader;
    @MockitoBean IncentiveStatsReader stats;

    static Stream<IncentiveOperation> operations() {
        return Stream.of(new IncentiveOperation(HttpMethod.GET, "/activities", null, 200),
                new IncentiveOperation(HttpMethod.GET, "/activities/" + ID, null, 200),
                new IncentiveOperation(HttpMethod.GET, "/tasks/" + ID, null, 200),
                new IncentiveOperation(HttpMethod.GET, "/stats", null, 200),
                new IncentiveOperation(HttpMethod.DELETE, "/activities/" + ID, DELETE_REASON, 204),
                new IncentiveOperation(HttpMethod.DELETE, "/tasks/" + ID, DELETE_REASON, 204),
                new IncentiveOperation(HttpMethod.POST, "/activities", ACTIVITY, 201),
                new IncentiveOperation(HttpMethod.PUT, "/activities/" + ID, ACTIVITY, 200),
                new IncentiveOperation(HttpMethod.POST, "/activities/" + ID + "/publish", VERSION, 200),
                new IncentiveOperation(HttpMethod.POST, "/activities/" + ID + "/archive", VERSION, 200),
                new IncentiveOperation(HttpMethod.GET, "/tasks", null, 200),
                new IncentiveOperation(HttpMethod.POST, "/tasks", TASK, 201),
                new IncentiveOperation(HttpMethod.PUT, "/tasks/" + ID, TASK, 200),
                new IncentiveOperation(HttpMethod.PATCH, "/tasks/" + ID + "/status", "{\"enabled\":false,\"expectedVersion\":0}", 200),
                new IncentiveOperation(HttpMethod.GET, "/badges", null, 200),
                new IncentiveOperation(HttpMethod.PUT, "/badges/CONTRIBUTOR", BADGE, 200),
                new IncentiveOperation(HttpMethod.GET, "/rankings/2026-01-01", null, 200),
                new IncentiveOperation(HttpMethod.POST, "/rankings/2026-01-01/settle", null, 200));
    }

    static Stream<Arguments> roleMatrix() {
        return operations().flatMap(op -> Arrays.stream(ActorRole.values()).map(role -> Arguments.of(op, role)));
    }

    @ParameterizedTest
    @MethodSource("roleMatrix")
    @DisplayName("各路由仅向管理员开放，游客收到 401，会员与审核员收到 403")
    void restrictsEachRoute(IncentiveOperation operation, ActorRole role) throws Exception {
        MockHttpServletRequestBuilder request = withCsrf(operation.request());
        if (role != ActorRole.GUEST) {
            request.with(user("operator").roles(role.roleName()));
        }
        int expected = switch (role) {
            case ADMIN -> operation.success();
            case GUEST -> 401;
            default -> 403;
        };
        mvc.perform(request).andExpect(status().is(expected));
    }

    static Stream<IncentiveOperation> writes() {
        return operations().filter(op -> op.method() != HttpMethod.GET);
    }

    @ParameterizedTest
    @MethodSource("writes")
    @DisplayName("缺失 SPA CSRF 的管理员写请求被拒绝")
    void requiresCsrf(IncentiveOperation operation) throws Exception {
        mvc.perform(operation.request().with(user("operator").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("缺失目标值无法创建任务")
    void requiresTarget() throws Exception {
        IncentiveOperation task = new IncentiveOperation(HttpMethod.POST, "/tasks", TASK.replace("\"targetValue\":1,", ""), 201);

        mvc.perform(withCsrf(task.request()).with(user("operator").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("版本冲突返回统一的 RFC 9457 错误码")
    void conflict() throws Exception {
        when(activities.publish(ID, 0)).thenThrow(new ConflictException("活动版本已变更"));
        IncentiveOperation publish = new IncentiveOperation(HttpMethod.POST, "/activities/" + ID + "/publish", VERSION, 200);

        mvc.perform(withCsrf(publish.request()).with(user("operator").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request) throws Exception {
        Cookie cookie = CsrfTestTokens.issue(mvc);
        return request.cookie(cookie).header(CsrfTestTokens.HEADER_NAME, cookie.getValue());
    }
}
