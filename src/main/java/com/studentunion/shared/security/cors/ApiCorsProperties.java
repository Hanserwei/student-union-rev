package com.studentunion.shared.security.cors;

import java.net.URI;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;

import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.trace.RequestIdFilter;

/**
 * 允许携带会话 Cookie 的前端源，默认空名单。每一项均须是独立且完整的浏览器 Origin。
 *
 * @param allowedOrigins 允许浏览器携带凭据访问 API 的完整源列表，默认空列表，仅开发环境可配置 HTTP localhost
 */
@ConfigurationProperties("app.cors")
public record ApiCorsProperties(@DefaultValue List<String> allowedOrigins) {

    static final String CSRF_HEADER = "X-XSRF-TOKEN";

    /** 固化绑定后的源名单，安全过滤链按运行环境校验协议。 */
    public ApiCorsProperties {
        allowedOrigins = List.copyOf(allowedOrigins);
    }

    /**
     * 生成 API 的精确源策略；空名单用于拒绝跨域预检。
     * @throws IllegalArgumentException 源包含通配符、路径、凭据或不符合当前环境的协议
     */
    CorsConfiguration configuration(boolean development) {
        allowedOrigins.forEach(origin -> validateOrigin(origin, development));
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(allowedOrigins);
        cors.setAllowCredentials(true);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of(HttpHeaders.CONTENT_TYPE, CSRF_HEADER, CityContextResolver.CITY_HEADER));
        cors.setExposedHeaders(List.of(RequestIdFilter.REQUEST_ID_HEADER, CSRF_HEADER));
        return cors;
    }

    static void validateOrigin(String origin, boolean development) {
        URI uri = URI.create(origin);
        boolean localHttp = development && "http".equals(uri.getScheme()) && "localhost".equals(uri.getHost());
        if ((!localHttp && !"https".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getRawUserInfo() != null || !uri.getRawPath().isEmpty()
                || uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getRawAuthority().endsWith(":")
                || uri.getPort() == 0 || uri.getPort() > 65535) {
            throw new IllegalArgumentException("CORS 仅接受完整 HTTPS 源或开发环境的 HTTP localhost 源");
        }
    }
}
