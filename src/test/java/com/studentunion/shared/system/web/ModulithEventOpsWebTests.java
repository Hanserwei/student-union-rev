package com.studentunion.shared.system.web;

import java.time.Instant;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.system.IncompletePublicationStatus;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.shared.system.PublicationMetadata;
import com.studentunion.shared.system.resubmission.FailedResubmissionResult;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ModulithEventOpsController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class})
@DisplayName("Spring Modulith 后台事件运维契约")
class ModulithEventOpsWebTests {
    private static final String ROOT = "/api/v1/admin/system/events";
    private static final UUID ID = UUID.randomUUID();
    private static final String SINGLE = "/" + ID + "/resubmit";
    private static final String BATCH = "/resubmit-failed";
    private static final String REASON = "{\"reason\":\"恢复投递\"}";

    @Autowired MockMvc mvc;
    @MockitoBean ModulithEventOpsService operations;

    static Stream<Arguments> permissions() {
        return Stream.of("/incomplete", "/stats", SINGLE, BATCH)
                .flatMap(path -> Arrays.stream(ActorRole.values()).map(role -> Arguments.of(path, role)));
    }

    @ParameterizedTest
    @MethodSource("permissions")
    @DisplayName("四个运维接口只接受管理员，合法写请求携带真实 SPA 令牌")
    void requiresAdmin(String path, ActorRole role) throws Exception {
        boolean write = path.equals(SINGLE) || path.equals(BATCH);
        MockHttpServletRequestBuilder request = write ? token(post(ROOT + path).contentType(MediaType.APPLICATION_JSON)
                .content(REASON)) : get(ROOT + path);
        if (role != ActorRole.GUEST) {
            request.with(user("operator").roles(role.roleName()));
        }
        int expected = switch (role) {
            case ADMIN -> 200;
            case GUEST -> 401;
            case MEMBER, REVIEWER -> 403;
        };

        mvc.perform(request).andExpect(status().is(expected));
        if (role != ActorRole.ADMIN) verifyNoInteractions(operations);
    }

    static List<String> writePaths() {
        return List.of(SINGLE, BATCH);
    }

    @ParameterizedTest
    @MethodSource("writePaths")
    @DisplayName("管理员缺少 CSRF Cookie 和请求头时拒绝重投")
    void csrf(String path) throws Exception {
        mvc.perform(adminPost(path, REASON)).andExpect(status().isForbidden());
        verifyNoInteractions(operations);
    }

    static Stream<Arguments> invalidWrites() {
        return Stream.of(Arguments.of(SINGLE, "{\"reason\":\" \"}"), Arguments.of(SINGLE, "{}"),
                Arguments.of(BATCH, "{\"reason\":\"" + "重".repeat(501) + "\"}"),
                Arguments.of(BATCH, "{\"reason\":\"重投\",\"olderThanSeconds\":-1}"),
                Arguments.of(BATCH, "{\"reason\":\"重投\",\"olderThanSeconds\":86401}"));
    }

    @ParameterizedTest
    @MethodSource("invalidWrites")
    @DisplayName("空原因、过长原因或越界秒数返回校验错误")
    void invalidWrite(String path, String body) throws Exception {
        mvc.perform(token(adminPost(path, body))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verifyNoInteractions(operations);
    }

    @ParameterizedTest
    @ValueSource(strings = {"status=COMPLETED", "size=101", "page=-1"})
    @DisplayName("查询限定未完成状态和有界分页")
    void invalidList(String query) throws Exception {
        mvc.perform(get(ROOT + "/incomplete?" + query).with(user("admin").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(operations);
    }

    @Test
    @DisplayName("队列按显式条件分页，投影只包含发布元数据")
    void list() throws Exception {
        PageQuery page = PageQuery.of(0, 20);
        given(operations.incomplete(IncompletePublicationStatus.FAILED, "Event", "listener", page))
                .willReturn(new PageResult<>(List.of(metadata()), page, 1));

        mvc.perform(get(ROOT + "/incomplete").param("status", "FAILED").param("eventType", "Event")
                        .param("listenerId", "listener").with(user("admin").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(ID.toString()))
                .andExpect(jsonPath("$.items[0].serializedEvent").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.items[0].serialized_event").doesNotHaveJsonPath());
    }

    @Test
    @DisplayName("单条重投返回最新元数据")
    void single() throws Exception {
        given(operations.resubmit(ID, "恢复投递")).willReturn(metadata());

        mvc.perform(token(adminPost(SINGLE, REASON))).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.serializedEvent").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.serialized_event").doesNotHaveJsonPath());
    }

    @Test
    @DisplayName("缺省秒数按零秒筛选并返回实际重投数")
    void batch() throws Exception {
        given(operations.resubmitFailed(0, "恢复投递")).willReturn(new FailedResubmissionResult(3, 2, false));

        mvc.perform(token(adminPost(BATCH, REASON))).andExpect(status().isOk())
                .andExpect(jsonPath("$.matchedCount").value(3)).andExpect(jsonPath("$.resubmittedCount").value(2));
    }

    @Test
    @DisplayName("指定的发布不存在时返回 404")
    void missing() throws Exception {
        given(operations.resubmit(ID, "恢复投递")).willThrow(new ResourceNotFoundException("发布不存在"));

        mvc.perform(token(adminPost(SINGLE, REASON))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("已经处理中的发布再次重投返回 409")
    void conflict() throws Exception {
        given(operations.resubmit(ID, "恢复投递")).willThrow(new ConflictException("正在处理"));

        mvc.perform(token(adminPost(SINGLE, REASON))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    private PublicationMetadata metadata() {
        return new PublicationMetadata(ID, "listener", "Event", Status.FAILED, Instant.EPOCH, null, 1);
    }

    private MockHttpServletRequestBuilder adminPost(String path, String body) {
        return post(ROOT + path).with(user("admin").roles(ActorRole.ADMIN.roleName()))
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private MockHttpServletRequestBuilder token(MockHttpServletRequestBuilder request) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return request.cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue());
    }
}
