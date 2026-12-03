package com.studentunion.shared.security;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

import com.studentunion.shared.web.problem.ProblemResponses;

final class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ProblemResponses problems;

    ProblemAuthenticationEntryPoint(ProblemResponses problems) {
        this.problems = problems;
    }

    /**
     * 将认证失败转换为统一的 HTTP 401 响应。
     *
     * @param request 当前 Servlet 请求
     * @param response 尚未提交的 Servlet 响应
     * @param exception 底层认证失败异常
     * @throws IOException 无法写出响应时
     */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        // 凭据验证的内部异常可能含有敏感信息，对外统一使用固定的认证错误描述。
        problems.write(response, problems.authenticationRequired(request));
    }
}
