package com.studentunion.identity.web.registration;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;

import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.problem.ProblemResponses;

/** 在 CSRF 检查之后、注册请求体解析与外部验证之前计数。 */
final class RegistrationThrottle implements HandlerInterceptor {
    private final RegistrationAttempts attempts;
    private final ProblemResponses problems;

    RegistrationThrottle(RegistrationAttempts attempts, ProblemResponses problems) {
        this.attempts = attempts;
        this.problems = problems;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if (!"POST".equals(request.getMethod())) {
            return true;
        }
        // 地址由 Servlet 容器按代理信任边界解析，业务代码不解读客户端提交的转发头。
        long retryAfter = attempts.retryAfterSeconds(request.getRemoteAddr());
        if (retryAfter == 0) {
            return true;
        }
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfter));
        problems.write(response, problems.create(request, HttpStatus.TOO_MANY_REQUESTS, ErrorCode.RATE_LIMITED,
                "注册尝试过于频繁，请在 " + retryAfter + " 秒后重试"));
        return false;
    }
}
