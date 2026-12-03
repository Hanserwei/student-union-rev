package com.studentunion.shared.web.problem;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Objects;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.context.request.WebRequest;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.shared.error.ErrorCode;

import static com.studentunion.shared.web.testsupport.WebSliceTestConfig.NOW;
import static com.studentunion.shared.web.trace.RequestIdFilter.REQUEST_ID_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("全局异常处理的框架边界")
class GlobalExceptionHandlerTests {

    @Test
    @DisplayName("非 Servlet WebRequest 也能安全生成脱敏错误与追踪标识")
    void handlesNonServletWebRequest() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        GlobalExceptionHandler handler = new GlobalExceptionHandler(
                new ProblemResponses(clock, JsonMapper.builder().build()));
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "private error");
        ErrorResponseException failure = new ErrorResponseException(HttpStatus.INTERNAL_SERVER_ERROR, body, null);
        WebRequest request = mock(WebRequest.class);

        ResponseEntity<Object> response = Objects.requireNonNull(handler.handleExceptionInternal(failure, body,
                new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        ProblemDetail problem = (ProblemDetail) Objects.requireNonNull(response.getBody());
        assertThat(problem.getDetail()).isEqualTo("The server could not complete the request.");
        assertThat(problem.getProperties()).containsEntry("code", ErrorCode.INTERNAL_ERROR.name())
                .containsEntry("traceId", response.getHeaders().getFirst(REQUEST_ID_HEADER));
    }
}
