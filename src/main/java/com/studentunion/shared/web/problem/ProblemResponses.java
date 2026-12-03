package com.studentunion.shared.web.problem;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.trace.RequestIdFilter;

/**
 * 统一构建和写出 RFC 9457 错误响应。MVC 和过滤器共用扩展字段、UTC 时间及请求追踪标识，
 * 响应描述由调用方提供可安全公开的信息。
 */
@Component
public final class ProblemResponses {

    private final Clock clock;
    private final JsonMapper json;

    /**
     * 使用应用共享时钟和 Jackson 3 的 Web 序列化配置。
     *
     * @param clock 响应时间来源
     * @param json 应用的 JSON 映射器
     */
    public ProblemResponses(Clock clock, JsonMapper json) {
        this.clock = clock;
        this.json = json;
    }

    /**
     * 创建不暴露凭据校验细节的 HTTP 401 响应。
     *
     * @param request 当前 Servlet 请求
     * @return 含统一扩展字段的认证失败响应
     */
    public ProblemDetail authenticationRequired(HttpServletRequest request) {
        return create(request, HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED,
                "Authentication is required for this resource.");
    }

    /**
     * 创建统一的 HTTP 403 响应，屏蔽内部授权及安全校验细节。
     *
     * @param request 当前 Servlet 请求
     * @return 含统一扩展字段的访问拒绝响应
     */
    public ProblemDetail accessDenied(HttpServletRequest request) {
        return create(request, HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN,
                "Access to this resource is forbidden.");
    }

    /**
     * 构建当前请求的标准错误响应，普通失败的字段错误列表为空。
     *
     * @param request 当前 Servlet 请求
     * @param status 对外 HTTP 状态
     * @param code 客户端可识别的稳定错误码
     * @param detail 可安全公开的错误描述
     * @return 与当前追踪标识关联的 ProblemDetail
     */
    public ProblemDetail create(HttpServletRequest request, HttpStatusCode status, ErrorCode code, String detail) {
        return create(RequestIdFilter.getOrCreate(request), status, code, detail, List.of());
    }

    ProblemDetail create(String traceId, HttpStatusCode status, ErrorCode code, String detail,
            List<FieldErrorDetail> fieldErrors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        // instance 标识本次错误的发生实例，使用服务端 UUID 可稳定追踪并避免暴露请求路径与敏感参数。
        problem.setInstance(URI.create("urn:uuid:" + traceId));
        problem.setProperty("code", code.name());
        problem.setProperty("timestamp", clock.instant().toString());
        problem.setProperty("traceId", traceId);
        problem.setProperty("fieldErrors", List.copyOf(fieldErrors));
        return problem;
    }

    /**
     * 在 MVC 处理前由过滤器直接写出标准 JSON 错误。
     *
     * @param response 尚未提交的 Servlet 响应
     * @param problem 统一构建的错误数据
     * @throws IOException 无法写入响应时
     */
    public void write(HttpServletResponse response, ProblemDetail problem) throws IOException {
        response.setStatus(problem.getStatus());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), problem);
    }
}
