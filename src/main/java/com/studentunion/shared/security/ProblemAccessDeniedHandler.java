package com.studentunion.shared.security;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import com.studentunion.shared.web.problem.ProblemResponses;

final class ProblemAccessDeniedHandler implements AccessDeniedHandler {

    private static final RequestMatcher MEMBER_WRITES = new OrRequestMatcher(
            PathPatternRequestMatcher.pathPattern("/api/v1/me/incentives/**"),
            PathPatternRequestMatcher.pathPattern("/api/v1/auctions/**"));
    private final ProblemResponses problems;
    private final AuthenticationTrustResolver trustResolver;

    ProblemAccessDeniedHandler(ProblemResponses problems, AuthenticationTrustResolver trustResolver) {
        this.problems = problems;
        this.trustResolver = trustResolver;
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
        // CSRF 可能先于路由授权拒绝写请求。会员专属操作对尚未登录者统一要求认证。
        boolean guest = !trustResolver.isAuthenticated(SecurityContextHolder.getContext().getAuthentication());
        if (guest && exception instanceof CsrfException && MEMBER_WRITES.matches(request)) {
            problems.write(response, problems.authenticationRequired(request));
        } else {
            problems.write(response, problems.accessDenied(request));
        }
    }
}
