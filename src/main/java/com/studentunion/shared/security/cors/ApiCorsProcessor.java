package com.studentunion.shared.security.cors;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.DefaultCorsProcessor;

import com.studentunion.shared.web.problem.ProblemResponses;

/** Spring 负责判定源、方法和请求头，将其拒绝结果映射到统一的 RFC 9457 响应。 */
final class ApiCorsProcessor extends DefaultCorsProcessor {
    private final ProblemResponses problems;

    ApiCorsProcessor(ProblemResponses problems) {
        this.problems = problems;
    }

    @Override
    public boolean processRequest(@Nullable CorsConfiguration config, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        boolean allowed = super.processRequest(config, request, response);
        if (!allowed) {
            problems.write(response, problems.accessDenied(request));
        }
        return allowed;
    }

    @Override
    protected void rejectRequest(ServerHttpResponse response) {
        // 默认实现会立即提交纯文本，延至 processRequest 持有原请求时写入 traceId 和错误契约。
    }
}
