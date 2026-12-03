package com.studentunion.shared.web.trace;

import java.io.IOException;
import java.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 在 Servlet 请求进入其他过滤器前建立服务端追踪标识，
 * 并在每次分派结束时恢复当前线程原有的 MDC 状态。
 */
@Component
// 必须早于城市解析及 Spring Security 过滤链，确保 400、401、403 等早期错误也带有请求标识。
@Order(Ordered.HIGHEST_PRECEDENCE)
public final class RequestIdFilter extends OncePerRequestFilter {

    /** 由服务端返回追踪标识的 HTTP 响应头。 */
    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    private static final String ATTRIBUTE = RequestIdFilter.class.getName() + ".requestId";
    private static final String MDC_KEY = "requestId";

    /**
     * 获取当前请求的服务端追踪标识，必要时首次生成并保存到请求属性。
     *
     * @param request 当前 Servlet 请求
     * @return 在该请求各次分派中保持一致的 UUID 字符串
     */
    public static String getOrCreate(HttpServletRequest request) {
        if (request.getAttribute(ATTRIBUTE) instanceof String id) {
            return id;
        }
        // 外部 X-Request-Id 不进入追踪上下文，避免客户端控制日志内容和请求关联标识。
        String id = UUID.randomUUID().toString();
        request.setAttribute(ATTRIBUTE, id);
        return id;
    }

    /** 业务审计沿用当前分派的追踪标识，非 HTTP 的用例调用独立分配服务端标识。 */
    public static String currentOrNew() {
        @Nullable String traceId = MDC.get(MDC_KEY);
        return traceId != null ? traceId : UUID.randomUUID().toString();
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        // 异步重新分派时复用请求属性中的 UUID，并恢复该线程的日志追踪上下文。
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String id = getOrCreate(request);
        response.setHeader(REQUEST_ID_HEADER, id);
        @Nullable String previousId = MDC.get(MDC_KEY);
        MDC.put(MDC_KEY, id);
        try {
            chain.doFilter(request, response);
        } finally {
            if (previousId == null) {
                MDC.remove(MDC_KEY);
            } else {
                MDC.put(MDC_KEY, previousId);
            }
        }
    }
}
