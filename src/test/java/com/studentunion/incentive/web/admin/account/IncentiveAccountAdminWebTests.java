package com.studentunion.incentive.web.admin.account;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.incentive.application.ledger.AdminAccountQueries;
import com.studentunion.incentive.application.ledger.ManualAdjustmentService;
import com.studentunion.incentive.application.ledger.view.AdjustmentReceipt;
import com.studentunion.incentive.domain.adjustment.ManualAdjustment;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.incentive.domain.adjustment.AdjustmentDirection.CREDIT;
import static com.studentunion.incentive.domain.adjustment.AdjustmentKind.POINTS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IncentiveAccountAdminController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("管理端查账与人工订正")
class IncentiveAccountAdminWebTests {
    private static final UUID USER = UUID.randomUUID();
    private static final String ADMIN = UUID.randomUUID().toString();
    private static final String ROOT = "/api/v1/admin/incentives/accounts/" + USER;
    private static final String REQUEST = """
            {"kind":"POINTS","direction":"CREDIT","amount":%s,"reason":"%s","idempotencyKey":"%s"}
            """;

    @Autowired MockMvc mvc;
    @MockitoBean AdminAccountQueries queries;
    @MockitoBean ManualAdjustmentService adjustments;

    static Stream<Arguments> routesAndRoles() {
        return Stream.of("", "/points-ledger", "/reputation-events", "/adjustments")
                .flatMap(path -> Stream.of(ActorRole.values()).map(role -> Arguments.of(path, role)));
    }

    @ParameterizedTest
    @MethodSource("routesAndRoles")
    @DisplayName("各账本接口仅允许已认证管理员，写请求按 SPA 方式提交 CSRF")
    void authorizesEachEndpoint(String path, ActorRole role) throws Exception {
        boolean write = path.equals("/adjustments");
        MockHttpServletRequestBuilder request = write
                ? withCsrf(post(ROOT + path).contentType("application/json").content(REQUEST.formatted(1, "核对", "k")))
                : get(ROOT + path);
        if (role != ActorRole.GUEST) {
            request.with(user(ADMIN).roles(role.roleName()));
        }

        int expected = switch (role) {
            case GUEST -> 401;
            case MEMBER, REVIEWER -> 403;
            case ADMIN -> write ? 201 : 200;
        };
        mvc.perform(request).andExpect(status().is(expected));
    }

    @Test
    @DisplayName("管理员缺失 CSRF 时不能记账")
    void requiresSpaCsrf() throws Exception {
        mvc.perform(post(ROOT + "/adjustments").with(user(ADMIN).roles(ActorRole.ADMIN.roleName()))
                        .contentType("application/json").content(REQUEST.formatted(2, "核对", "k")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(adjustments);
    }

    @ParameterizedTest
    @CsvSource(value = {"0|核对|k", "-1|核对|k", "1.5|核对|k", "1|''|k", "1|核对|''", "1|核对|a\\tb"}, delimiter = '|')
    @DisplayName("非正数或小数金额、空白原因、空键及含控制字符的键均返回 400")
    void validatesBody(String amount, String reason, String key) throws Exception {
        mvc.perform(asAdmin(REQUEST.formatted(amount, reason, key))).andExpect(status().isBadRequest());

        verifyNoInteractions(adjustments);
    }

    @Test
    @DisplayName("成功调账返回真实分录号与变动余额")
    void returnsReceipt() throws Exception {
        UUID id = UUID.randomUUID();
        ManualAdjustment command = new ManualAdjustment(POINTS, CREDIT, 2, "k", "核对");
        CurrentUser actor = new CurrentUser(ADMIN, Set.of(ActorRole.ADMIN));
        when(adjustments.adjust(USER, command, actor))
                .thenReturn(new AdjustmentReceipt(id, USER, POINTS, CREDIT, 2, 5, 7));

        mvc.perform(asAdmin(REQUEST.formatted(2, "核对", "k")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ledgerEntryId").value(id.toString()))
                .andExpect(jsonPath("$.balanceBefore").value(5))
                .andExpect(jsonPath("$.balanceAfter").value(7));
    }

    @Test
    @DisplayName("重复使用已入账键发起不同指令时返回 409")
    void returnsConflict() throws Exception {
        when(adjustments.adjust(any(), any(), any())).thenThrow(new ConflictException("该键已用于其他调账"));

        mvc.perform(asAdmin(REQUEST.formatted(2, "核对", "k")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    private MockHttpServletRequestBuilder asAdmin(String body) throws Exception {
        return withCsrf(post(ROOT + "/adjustments").contentType("application/json").content(body))
                .with(user(ADMIN).roles(ActorRole.ADMIN.roleName()));
    }

    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return request.cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue());
    }
}
