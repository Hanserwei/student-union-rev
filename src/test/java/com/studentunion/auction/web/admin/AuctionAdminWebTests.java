package com.studentunion.auction.web.admin;

import java.util.Arrays;
import java.util.List;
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

import com.studentunion.auction.application.AuctionAdminService;
import com.studentunion.auction.application.admin.AuctionCancellationReceipt;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.auction.infrastructure.AdminAuctionReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuctionAdminController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("管理员竞拍路由权限、CSRF 与动作回执")
class AuctionAdminWebTests {
    private static final String ROOT = "/api/v1/admin/auctions";
    private static final UUID ID = UUID.randomUUID();
    private static final String CONFIG = """
            {"title":"资格","itemDescription":"说明","rulesText":"规则","noticeText":"须知",
             "startsAt":"2026-01-02T10:00:00Z","scheduledEndsAt":"2026-01-02T11:00:00Z","expectedVersion":0}
            """;
    private static final String VERSION = "{\"expectedVersion\":0}";
    private static final String CANCEL = "{\"reason\":\"人工撤场\",\"expectedVersion\":0}";
    @Autowired
    MockMvc mvc;
    @MockitoBean
    AdminAuctionReader reads;
    @MockitoBean
    AuctionAdminService writes;

    private static Stream<String> routes() {
        return Stream.of("GET ", "GET /stats", "POST ", "GET /{id}", "PUT /{id}", "DELETE /{id}", "POST /{id}/activate",
                "POST /{id}/cancel", "POST /{id}/settle", "GET /{id}/bids", "GET /{id}/holds", "GET /qualifications");
    }

    static Stream<Arguments> permissions() {
        return routes().flatMap(route -> Arrays.stream(ActorRole.values()).map(role -> Arguments.of(route, role)));
    }

    @ParameterizedTest
    @MethodSource("permissions")
    @DisplayName("场次运营端点均须管理员权限，所有合法写请求附带真实 SPA 令牌")
    void matrix(String route, ActorRole role) throws Exception {
        String[] parts = route.split(" ", -1);
        String method = parts[0];
        String suffix = parts[1];
        String body = switch (suffix) {
            case "" -> CONFIG;
            case "/{id}" -> method.equals("DELETE") ? CANCEL : CONFIG;
            case "/{id}/cancel" -> CANCEL;
            default -> VERSION;
        };
        MockHttpServletRequestBuilder call = call(method, suffix, body, role);
        if (!method.equals("GET")) {
            token(call);
        }

        int expected = switch (role) {
            case GUEST -> 401;
            case MEMBER, REVIEWER -> 403;
            case ADMIN -> switch (method) {
                case "DELETE" -> 204;
                case "POST" -> suffix.isEmpty() ? 201 : 200;
                default -> 200;
            };
        };
        mvc.perform(call).andExpect(status().is(expected));
    }

    static Stream<String> writes() {
        return routes().filter(route -> !route.startsWith("GET"));
    }

    @ParameterizedTest
    @MethodSource("writes")
    @DisplayName("管理员遗漏 SPA 令牌时所有写入均拒绝")
    void csrf(String route) throws Exception {
        String[] parts = route.split(" ", -1);
        mvc.perform(call(parts[0], parts[1], VERSION, ActorRole.ADMIN)).andExpect(status().isForbidden());
    }

    static List<String> invalidCancel() {
        return List.of("{\"reason\":\"未提供版本\"}", "{\"expectedVersion\":0,\"reason\":\" \"}",
                "{\"reason\":\"过时版本\",\"expectedVersion\":-1}");
    }

    @ParameterizedTest
    @MethodSource("invalidCancel")
    @DisplayName("取消必须提交非负版本与非空原因")
    void invalid(String body) throws Exception {
        mvc.perform(token(call("POST", "/{id}/cancel", body, ActorRole.ADMIN)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    static Stream<Arguments> invalidDeletes() {
        return Stream.of(Arguments.of("{\"reason\":\"清理\"}", "expectedVersion"),
                Arguments.of("{\"reason\":\"清理\",\"expectedVersion\":-1}", "expectedVersion"),
                Arguments.of("{\"reason\":\" \",\"expectedVersion\":0}", "reason"),
                Arguments.of("{\"reason\":\"" + "字".repeat(501) + "\",\"expectedVersion\":0}", "reason"));
    }

    @ParameterizedTest
    @MethodSource("invalidDeletes")
    @DisplayName("删除请求返回具体的版本或原因字段校验错误")
    void deleteValidation(String body, String field) throws Exception {
        mvc.perform(token(call("DELETE", "/{id}", body, ActorRole.ADMIN)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value(field));
    }

    @Test
    @DisplayName("找不到待删除场次时返回 404")
    void missingDelete() throws Exception {
        doThrow(new ResourceNotFoundException("找不到拍卖场次")).when(writes).delete(eq(ID), eq(0L), eq("人工撤场"), any());

        mvc.perform(token(call("DELETE", "/{id}", CANCEL, ActorRole.ADMIN))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("删除受资金历史保护的场次返回 409 和业务说明")
    void deleteConflict() throws Exception {
        doThrow(new ConflictException("场次已有出价记录，无法删除")).when(writes).delete(eq(ID), eq(0L), eq("人工撤场"), any());

        mvc.perform(token(call("DELETE", "/{id}", CANCEL, ActorRole.ADMIN)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("场次已有出价记录，无法删除"));
    }

    @Test
    @DisplayName("未到期的手动结算返回明确的状态冲突")
    void settleConflict() throws Exception {
        when(writes.settleNow(eq(ID), eq(0L), any())).thenThrow(new ConflictException("场次尚未到期"));

        mvc.perform(token(call("POST", "/{id}/settle", VERSION, ActorRole.ADMIN)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("取消回执包含释放担保的人数、积分和持久化后版本")
    void cancelled() throws Exception {
        when(writes.cancel(eq(ID), eq(0L), eq("人工撤场"), any()))
                .thenReturn(new AuctionCancellationReceipt(ID, AuctionStatus.CANCELLED, 1, 2, 750));

        mvc.perform(token(call("POST", "/{id}/cancel", CANCEL, ActorRole.ADMIN)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.refundedCount").value(2))
                .andExpect(jsonPath("$.refundedPointsTotal").value(750)).andExpect(jsonPath("$.version").value(1));
    }

    private MockHttpServletRequestBuilder call(String method, String suffix, String body, ActorRole role) {
        MockHttpServletRequestBuilder call = request(HttpMethod.valueOf(method), ROOT + suffix, ID);
        if (role != ActorRole.GUEST) {
            call.with(user(ID.toString()).roles(role.roleName()));
        }
        if (!method.equals("GET")) {
            call.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return call;
    }

    private MockHttpServletRequestBuilder token(MockHttpServletRequestBuilder request) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return request.cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue());
    }
}
