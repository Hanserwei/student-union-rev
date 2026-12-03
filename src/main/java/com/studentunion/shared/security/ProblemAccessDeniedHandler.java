package com.studentunion.shared.security;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;

import com.studentunion.shared.web.problem.ProblemResponses;

final class ProblemAccessDeniedHandler implements AccessDeniedHandler {

    private final ProblemResponses problems;

    ProblemAccessDeniedHandler(ProblemResponses problems) {
        this.problems = problems;
    }

    /**
     * 统一处理授权不足与 CSRF 校验失败，避免暴露内部安全策略细节。
     *
     * @param request 当前 Servlet 请求
     * @param response 尚未提交的 Servlet 响应
     * @param exception 底层访问拒绝异常
     * @throws IOException 无法写出响应时
     */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException exception)
            throws IOException {
        problems.write(response, problems.accessDenied(request));
    }
}
