package com.studentunion.shared.web.problem;

import java.util.Objects;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.CsrfTestTokens.HEADER_NAME;
import static com.studentunion.shared.web.testsupport.ProblemAssertions.expectProblem;
import static com.studentunion.shared.web.testsupport.TestEndpointsController.VALIDATION;
import static com.studentunion.shared.web.trace.RequestIdFilter.REQUEST_ID_HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@WebMvcTest(controllers = TestEndpointsController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class})
@DisplayName("全局 RFC 9457 异常映射")
class GlobalExceptionHandlerWebTests {

    @Autowired
    MockMvc mvc;

    @Nested
    @DisplayName("领域异常契约")
    class DomainErrors {

        @ParameterizedTest
        @CsvSource({
                "business, BAD_REQUEST, BUSINESS_ERROR",
                "specific-business, BAD_REQUEST, VALIDATION_FAILED",
                "missing, NOT_FOUND, RESOURCE_NOT_FOUND",
                "forbidden, FORBIDDEN, FORBIDDEN",
                "conflict, CONFLICT, CONFLICT"
        })
        @DisplayName("按领域异常类型和具体业务错误码返回 HTTP 状态")
        void mapsDomainException(String failure, HttpStatus expected, ErrorCode code) throws Exception {
            expectProblem(mvc, get("/api/v1/public/test/failure/{failure}", failure), expected, code)
                    .andExpect(jsonPath("$.fieldErrors").isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"lock-conflict", "40P01", "40001"})
    @DisplayName("争锁或串行化失败时返回可重试的 409 并屏蔽数据库细节")
    void mapsLockConflict(String failure) throws Exception {
        expectProblem(mvc, get("/api/v1/public/test/failure/{failure}", failure), HttpStatus.CONFLICT, ErrorCode.CONFLICT)
                .andExpect(content().string(not(containsString("数据库锁详情"))));
    }

    @Nested
    @DisplayName("请求验证错误")
    class ValidationErrors {

        @ParameterizedTest
        @ValueSource(strings = {"{\"value\":\"\"}", "{}"})
        @DisplayName("Bean Validation 拒绝空白或缺失的必填字段")
        void rejectsInvalidRequestBody(String body) throws Exception {
            Cookie token = CsrfTestTokens.issue(mvc);

            expectProblem(mvc, post(VALIDATION).cookie(token).header(HEADER_NAME, token.getValue())
                            .contentType(MediaType.APPLICATION_JSON).content(body),
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED)
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("value"))
                    .andExpect(jsonPath("$.fieldErrors[0].message").isNotEmpty());
        }

        @Test
        @DisplayName("ConstraintViolationException 映射为字段级验证错误")
        void mapsConstraintViolations() throws Exception {
            expectProblem(mvc, get("/api/v1/public/test/constraint"),
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED)
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("value"))
                    .andExpect(jsonPath("$.fieldErrors[0].message").isNotEmpty());
        }

        @Test
        @DisplayName("控制器参数约束失败时提供参数名称和违规说明")
        void mapsMethodParameterValidation() throws Exception {
            expectProblem(mvc, get("/api/v1/public/test/method-parameter").param("value", ""),
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED)
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("value"))
                    .andExpect(jsonPath("$.fieldErrors[0].message").isNotEmpty());
        }
    }

    @Nested
    @DisplayName("MVC 框架异常")
    class FrameworkErrors {

        @Test
        @DisplayName("公开路径下不存在的资源使用统一 HTTP 404")
        void mapsMissingResource() throws Exception {
            expectProblem(mvc, get("/api/v1/public/test/unknown-path"),
                    HttpStatus.NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND);
        }

        @Test
        @DisplayName("不支持的 HTTP 方法保留框架 Allow 响应头")
        void preservesAllowedMethods() throws Exception {
            expectProblem(mvc, get(VALIDATION), HttpStatus.METHOD_NOT_ALLOWED, ErrorCode.REQUEST_REJECTED)
                    .andExpect(header().string(HttpHeaders.ALLOW, containsString("POST")));
        }

        @Test
        @DisplayName("非法 JSON 通过统一的请求拒绝契约返回")
        void rejectsMalformedJson() throws Exception {
            Cookie token = CsrfTestTokens.issue(mvc);

            expectProblem(mvc, post(VALIDATION).cookie(token).header(HEADER_NAME, token.getValue())
                            .contentType(MediaType.APPLICATION_JSON).content("{"),
                    HttpStatus.BAD_REQUEST, ErrorCode.REQUEST_REJECTED)
                    .andExpect(jsonPath("$.fieldErrors").isEmpty());
        }

        @Test
        @DisplayName("控制器返回值校验失败属于脱敏的服务端错误")
        void redactsMethodReturnValidation() throws Exception {
            expectProblem(mvc, get("/api/v1/public/test/method-return"),
                    HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR)
                    .andExpect(jsonPath("$.fieldErrors").isEmpty())
                    .andExpect(jsonPath("$.detail").value("The server could not complete the request."));
        }
    }

    @Nested
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("认证与内部错误脱敏")
    class SensitiveErrors {

        @Test
        @DisplayName("MVC 认证异常屏蔽底层凭据细节")
        void redactsAuthenticationFailure() throws Exception {
            expectProblem(mvc, get("/api/v1/public/test/failure/authentication"),
                    HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED)
                    .andExpect(content().string(not(containsString("private exception details"))));
        }

        @Test
        @DisplayName("未知异常对客户端脱敏且服务端保留追踪标识与堆栈")
        void redactsUnexpectedFailure(CapturedOutput output) throws Exception {
            MvcResult result = expectProblem(mvc, get("/api/v1/public/test/failure/unexpected"),
                    HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR)
                    .andExpect(jsonPath("$.detail").value("The server could not complete the request."))
                    .andExpect(jsonPath("$.fieldErrors").isEmpty())
                    .andExpect(jsonPath("$.stackTrace").doesNotExist())
                    .andExpect(content().string(not(containsString("private exception details"))))
                    .andReturn();

            String traceId = Objects.requireNonNull(result.getResponse().getHeader(REQUEST_ID_HEADER));
            assertThat(output.getAll()).contains("Request " + traceId + " failed with HTTP 500",
                    "java.lang.IllegalStateException: private exception details",
                    TestEndpointsController.class.getName() + ".fail(TestEndpointsController.java:");
        }
    }
}
