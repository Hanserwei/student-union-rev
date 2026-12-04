package com.studentunion.shared.web.city;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.problem.ProblemResponses;

@Component
// 紧随请求追踪过滤器并早于 Security，保证城市格式错误也具有统一的请求标识与错误响应。
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
final class CityContextFilter extends OncePerRequestFilter {

    private static final PathPatternRequestMatcher ADMIN = PathPatternRequestMatcher.pathPattern("/api/v1/admin/**");

    private static final PathPatternRequestMatcher REVIEW_CITIES =
            PathPatternRequestMatcher.pathPattern("/api/v1/review/cities/**");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // 后台按显式查询条件或目标资源定位城市，浏览器遗留的城市头不参与解析。
        return ADMIN.matches(request) || REVIEW_CITIES.matches(request);
    }

    private final CityContextResolver resolver;
    private final ProblemResponses problems;

    CityContextFilter(CityContextResolver resolver, ProblemResponses problems) {
        this.resolver = resolver;
        this.problems = problems;
    }

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        // Servlet 异步重新分派可能使用不同线程，需要为该分派重新绑定城市。
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        CityCode city;
        try {
            city = resolver.resolve(request);
        } catch (IllegalArgumentException exception) {
            problems.write(response, problems.create(request, HttpStatus.BAD_REQUEST, ErrorCode.INVALID_CITY_CODE,
                    "X-City-Code must contain 1 to 16 lowercase ASCII letters or digits."));
            return;
        }
        CityContextHolder.set(city);
        try {
            chain.doFilter(request, response);
        } finally {
            // 请求分派结束时释放线程局部状态，异常路径及虚拟线程同样遵守此生命周期。
            CityContextHolder.clear();
        }
    }
}
