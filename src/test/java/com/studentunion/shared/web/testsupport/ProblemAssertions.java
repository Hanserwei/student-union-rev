package com.studentunion.shared.web.testsupport;

import java.util.Objects;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.shared.error.ErrorCode;

import static com.studentunion.shared.web.testsupport.WebSliceTestConfig.NOW;
import static com.studentunion.shared.web.trace.RequestIdFilter.REQUEST_ID_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web 切片统一的 RFC 9457 契约断言，覆盖 HTTP 状态、扩展字段及请求追踪的一致性。
 */
public final class ProblemAssertions {

    private ProblemAssertions() {
    }

    /**
     * 执行测试请求并验证完整的 ProblemDetail 响应契约。
     * RFC 9457 允许省略默认的 about:blank type。
     *
     * @param mvc 当前测试的 MockMvc
     * @param request 待执行的请求
     * @param expected 预期 HTTP 状态
     * @param code 预期稳定错误码
     * @return 可继续追加场景特定断言的 ResultActions
     * @throws Exception 请求执行或契约校验失败
     */
    public static ResultActions expectProblem(MockMvc mvc, MockHttpServletRequestBuilder request,
            HttpStatus expected, ErrorCode code) throws Exception {
        return mvc.perform(request)
                .andExpect(status().is(expected.value()))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.status").value(expected.value()))
                .andExpect(jsonPath("$.code").value(code.name()))
                .andExpect(jsonPath("$.timestamp").value(NOW.toString()))
                .andExpect(jsonPath("$.fieldErrors").isArray())
                .andExpect(header().exists(REQUEST_ID_HEADER))
                .andExpect(result -> {
                    String traceId = Objects.requireNonNull(result.getResponse().getHeader(REQUEST_ID_HEADER));
                    assertThat(UUID.fromString(traceId).toString()).isEqualTo(traceId);
                    jsonPath("$.traceId").value(traceId).match(result);
                    jsonPath("$.instance").value("urn:uuid:" + traceId).match(result);
                });
    }
}
