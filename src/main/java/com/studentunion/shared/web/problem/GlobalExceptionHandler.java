package com.studentunion.shared.web.problem;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.relational.core.conversion.DbActionExecutionException;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ContentTooLargeException;
import com.studentunion.shared.error.DomainException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.error.ServiceUnavailableException;
import com.studentunion.shared.web.trace.RequestIdFilter;

@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final RequestMatcher OPERATIONS = new OrRequestMatcher(
            PathPatternRequestMatcher.pathPattern("/api/v1/admin/**"),
            PathPatternRequestMatcher.pathPattern("/api/v1/review/**"));

    private final ProblemResponses problems;

    GlobalExceptionHandler(ProblemResponses problems) {
        this.problems = problems;
    }

    @ExceptionHandler(DomainException.class)
    ResponseEntity<ProblemDetail> handleDomain(DomainException exception, HttpServletRequest request) {
        HttpStatus status = switch (exception) {
            case BusinessException ignored -> HttpStatus.BAD_REQUEST;
            case ResourceNotFoundException ignored -> HttpStatus.NOT_FOUND;
            case ForbiddenException ignored -> HttpStatus.FORBIDDEN;
            case ContentTooLargeException ignored -> HttpStatus.CONTENT_TOO_LARGE;
            case ConflictException ignored -> HttpStatus.CONFLICT;
            case ServiceUnavailableException ignored -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        if (status.is5xxServerError()) {
            log.error("请求 {} 的依赖服务暂不可用", RequestIdFilter.getOrCreate(request), exception);
        }
        String detail = Objects.requireNonNullElse(exception.getMessage(), "The request could not be processed.");
        return response(problems.create(request, status, exception.code(), detail));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemDetail> handleConstraintViolations(ConstraintViolationException exception,
            HttpServletRequest request) {
        List<FieldErrorDetail> fields = exception.getConstraintViolations().stream()
                .map(violation -> fieldError(violation.getPropertyPath().toString(), violation.getMessage()))
                .toList();
        return response(validationProblem(RequestIdFilter.getOrCreate(request), fields));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> handleAccessDenied(HttpServletRequest request) {
        return response(problems.accessDenied(request));
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> handleAuthentication(HttpServletRequest request) {
        return response(problems.authenticationRequired(request));
    }

    /** JDBC 可能把数据库报告的并发写入或唯一键冲突包装为聚合动作异常。 */
    @ExceptionHandler({DataAccessException.class, DbActionExecutionException.class})
    ResponseEntity<ProblemDetail> handlePersistence(RuntimeException failure, HttpServletRequest request) {
        for (@Nullable Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof PessimisticLockingFailureException || cause instanceof SQLException sql
                    && ("40P01".equals(sql.getSQLState()) || "40001".equals(sql.getSQLState()))) {
                return response(problems.create(request, HttpStatus.CONFLICT, ErrorCode.CONFLICT,
                        "记录发生并发修改，请重新读取后再提交"));
            }
            if (cause instanceof OptimisticLockingFailureException || cause instanceof DuplicateKeyException) {
                return response(problems.create(request, HttpStatus.CONFLICT, ErrorCode.CONFLICT,
                        "记录已存在或版本已变更，请重新读取后再提交"));
            }
        }
        return handleUnexpected(failure, request);
    }

    /** 后台编辑用例复用聚合构造与值对象校验，参数错误只返回安全的输入提示。 */
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ProblemDetail> handleInvalidArgument(IllegalArgumentException invalid, HttpServletRequest request) {
        if (OPERATIONS.matches(request)) {
            return response(validationProblem(RequestIdFilter.getOrCreate(request), List.of()));
        }
        return handleUnexpected(invalid, request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception exception, HttpServletRequest request) {
        return response(internalProblem(exception, RequestIdFilter.getOrCreate(request),
                HttpStatus.INTERNAL_SERVER_ERROR));
    }

    /**
     * 在保留 MVC 框架状态及必要响应头的同时，统一错误契约并屏蔽内部异常描述。
     * 非 Servlet WebRequest 也使用服务端生成的追踪标识，避免类型转换失败。
     *
     * @param exception MVC 正在处理的异常
     * @param body 框架生成的原始响应体，可能为空
     * @param headers 框架要求保留的响应头
     * @param status 框架选定的 HTTP 状态
     * @param request 当前 WebRequest
     * @return 统一错误响应，Servlet 响应已经提交时为空
     */
    @Override
    protected @Nullable ResponseEntity<Object> handleExceptionInternal(Exception exception, @Nullable Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String traceId = request instanceof ServletWebRequest servletRequest
                ? RequestIdFilter.getOrCreate(servletRequest.getRequest())
                : UUID.randomUUID().toString();
        ProblemDetail problem = frameworkProblem(exception, status, traceId);

        HttpHeaders problemHeaders = new HttpHeaders();
        problemHeaders.putAll(headers);
        problemHeaders.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        problemHeaders.set(RequestIdFilter.REQUEST_ID_HEADER, traceId);
        return super.handleExceptionInternal(exception, problem, problemHeaders, status, request);
    }

    /**
     * 将 MVC 输入校验与其他框架失败映射到公开错误契约。
     * 返回值校验等服务端错误优先采用 5xx 脱敏响应。
     */
    private ProblemDetail frameworkProblem(Exception exception, HttpStatusCode status, String traceId) {
        if (status.is5xxServerError()) {
            return internalProblem(exception, traceId, status);
        }

        return switch (exception) {
            case MethodArgumentNotValidException invalid -> validationProblem(traceId, bindingErrors(invalid));
            case HandlerMethodValidationException invalid -> validationProblem(traceId, parameterErrors(invalid));
            default -> rejectedProblem(traceId, status);
        };
    }

    private static List<FieldErrorDetail> bindingErrors(MethodArgumentNotValidException exception) {
        return exception.getBindingResult().getAllErrors().stream()
                .map(error -> fieldError(error instanceof FieldError field ? field.getField() : "request",
                        error.getDefaultMessage()))
                .toList();
    }

    /**
     * 保留绑定对象的字段路径，普通参数出错时使用方法签名中的参数名。
     * 缺少参数名元数据时仍提供可识别的请求级错误。
     */
    private static List<FieldErrorDetail> parameterErrors(HandlerMethodValidationException exception) {
        return exception.getParameterValidationResults().stream().flatMap(result -> {
            String parameter = Objects.requireNonNullElse(result.getMethodParameter().getParameterName(), "request");
            return result.getResolvableErrors().stream()
                    .map(error -> fieldError(error instanceof FieldError field ? field.getField() : parameter,
                            error.getDefaultMessage()));
        }).toList();
    }

    private ProblemDetail rejectedProblem(String traceId, HttpStatusCode status) {
        if (status.isSameCodeAs(HttpStatus.CONTENT_TOO_LARGE)) {
            return problems.create(traceId, status, ErrorCode.CONTENT_TOO_LARGE, "文件超过上传容量限制", List.of());
        }
        if (status.isSameCodeAs(HttpStatus.NOT_FOUND)) {
            return problems.create(traceId, status, ErrorCode.RESOURCE_NOT_FOUND,
                    "The requested resource was not found.", List.of());
        }
        return problems.create(traceId, status, ErrorCode.REQUEST_REJECTED,
                "The request could not be processed.", List.of());
    }

    private ProblemDetail validationProblem(String traceId, List<FieldErrorDetail> fields) {
        return problems.create(traceId, HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED,
                "Request validation failed.", fields);
    }

    private ProblemDetail internalProblem(Exception exception, String traceId, HttpStatusCode status) {
        log.error("Request {} failed with HTTP {}", traceId, status.value(), exception);
        return problems.create(traceId, status, ErrorCode.INTERNAL_ERROR,
                "The server could not complete the request.", List.of());
    }

    private static FieldErrorDetail fieldError(String field, @Nullable String message) {
        return new FieldErrorDetail(field, Objects.requireNonNullElse(message, "Invalid value."));
    }

    private static ResponseEntity<ProblemDetail> response(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus()).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }
}
