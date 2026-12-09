package com.studentunion;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan.Filter;
import org.springframework.context.annotation.FilterType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.media.application.admin.MediaJobRetryService;
import com.studentunion.shared.batch.testsupport.AdminBatchWebFixture;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TestEndpointsController.class, includeFilters = @Filter(type = FilterType.REGEX,
        pattern = {".*\\.MediaJobBatchController", ".*\\.EventResubmissionBatchController"}))
@DisplayName("按勾选标识批量处理任务与发布记录")
class OpsSelectionBatchWebTests extends AdminBatchWebFixture {
    private static final String MEDIA = "media/jobs/batch-retry";
    private static final String EVENTS = "system/events/batch-resubmit";
    @MockitoBean MediaJobRetryService retries;
    @MockitoBean ModulithEventOpsService operations;

    static Stream<Arguments> invalidRequests() {
        return Stream.of(MEDIA, EVENTS).flatMap(path -> {
            String field = path.equals(MEDIA) ? "jobIds" : "publicationIds";
            String ids = "[\"" + ID + "\"]";
            String tooMany = Stream.generate(UUID::randomUUID).limit(101).map(id -> "\"" + id + "\"")
                    .collect(Collectors.joining(",", "[", "]"));

            return Stream.of(Arguments.of(path, body(field, ids, " ")),
                    Arguments.of(path, body(field, ids, "长".repeat(501))),
                    Arguments.of(path, body(field, "[]", "复核")), Arguments.of(path, body(field, "null", "复核")),
                    Arguments.of(path, body(field, "[null]", "复核")), Arguments.of(path, body(field, "[\"无效\"]", "复核")),
                    Arguments.of(path, body(field, "[\"" + ID + "\",\"" + ID + "\"]", "复核")),
                    Arguments.of(path, body(field, tooMany, "复核")));
        });
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    @DisplayName("原因或标识列表无效时整批拒绝，首项事务尚未开始")
    void preflight(String path, String body) throws Exception {
        submit(POST, path, body).andExpect(status().isBadRequest());

        verifyNoInteractions(retries, operations, transactions);
    }

    @ParameterizedTest
    @CsvSource({MEDIA + ", jobIds", EVENTS + ", publicationIds"})
    @DisplayName("状态冲突及目标缺失按输入顺序返回，后续合格项仍然提交")
    void isolatedResults(String path, String field) throws Exception {
        UUID missing = UUID.randomUUID();
        UUID eligible = UUID.randomUUID();
        if (path.equals(MEDIA)) {
            when(retries.retry(eq(ID), any(), any())).thenThrow(new ConflictException("任务状态冲突"));
            when(retries.retry(eq(missing), any(), any())).thenThrow(new ResourceNotFoundException("任务不存在"));
        } else {
            when(operations.resubmit(eq(ID), any())).thenThrow(new ConflictException("发布状态冲突"));
            when(operations.resubmit(eq(missing), any())).thenThrow(new ResourceNotFoundException("发布不存在"));
        }
        String request = body(field, json.writeValueAsString(List.of(ID, missing, eligible)), "恢复处理");

        submit(POST, path, request).andExpect(status().isOk()).andExpect(jsonPath("$.succeededCount").value(1))
                .andExpect(jsonPath("$.failedCount").value(2))
                .andExpect(jsonPath("$.items[0].errorCode").value("CONFLICT"))
                .andExpect(jsonPath("$.items[1].errorCode").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.items[2].id").value(eligible.toString()))
                .andExpect(jsonPath("$.items[2].status").value("SUCCEEDED"));
    }

    @ParameterizedTest
    @CsvSource({MEDIA + ", jobIds", EVENTS + ", publicationIds"})
    @DisplayName("携带有效 CSRF 的审核员不能重试管理任务")
    void requiresAdmin(String path, String field) throws Exception {
        MockHttpServletRequestBuilder request = adminRequest(POST, path, body(field, "[\"" + ID + "\"]", "复核"))
                .with(user(ID.toString()).roles(ActorRole.REVIEWER.roleName()));

        mvc.perform(CsrfTestTokens.withToken(mvc, request)).andExpect(status().isForbidden());
        verifyNoInteractions(retries, operations, transactions);
    }

    @ParameterizedTest
    @CsvSource({MEDIA + ", jobIds", EVENTS + ", publicationIds"})
    @DisplayName("管理员缺少 CSRF 时拒绝整个批次")
    void requiresCsrf(String path, String field) throws Exception {
        mvc.perform(adminRequest(POST, path, body(field, "[\"" + ID + "\"]", "复核")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(retries, operations, transactions);
    }

    private static String body(String field, String ids, String reason) {
        return "{\"%s\":%s,\"reason\":\"%s\"}".formatted(field, ids, reason);
    }
}
