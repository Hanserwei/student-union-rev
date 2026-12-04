package com.studentunion.shared.web.city;

import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/**
 * 请求城市解析策略，显式城市请求头优先，其次使用完整域名映射和默认城市。
 * 解析结果用于路由上下文，资源授权仍由业务服务端独立校验。
 */
@Component
public final class CityContextResolver {

    /** 客户端显式指定路由城市的请求头。 */
    public static final String CITY_HEADER = "X-City-Code";

    private final CityCode defaultCity;
    private final Map<String, CityCode> cityDomains;

    /**
     * 初始化并规范化部署端的城市及域名配置，以便尽早发现城市代码或映射冲突。
     *
     * @param properties 城市路由配置
     * @throws IllegalArgumentException 配置中的城市代码无效
     * @throws IllegalStateException 规范化后的域名重复
     */
    public CityContextResolver(CityContextProperties properties) {
        this.defaultCity = new CityCode(properties.defaultCity());
        @Nullable Map<String, String> domains = properties.cityDomains();
        this.cityDomains = domains == null ? Map.of() : domains.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(entry -> normalizeHost(entry.getKey()),
                        entry -> new CityCode(entry.getValue())));
    }

    /**
     * 依据请求及部署配置选择当前城市。
     *
     * @param request 当前 Servlet 请求
     * @return 已校验格式的城市代码
     * @throws IllegalArgumentException 显式提供的城市请求头格式无效
     */
    public CityCode resolve(HttpServletRequest request) {
        @Nullable String header = request.getHeader(CITY_HEADER);
        if (header != null) {
            return new CityCode(header);
        }
        // 当前部署未信任代理转发头，域名映射仅依据容器解析的 serverName。
        return cityDomains.getOrDefault(normalizeHost(request.getServerName()), defaultCity);
    }

    /**
     * 将显式城市路径转换为鉴权所需的领域值，不读取请求头或站点默认值。
     * @throws BusinessException 路径城市格式非法，对外返回 INVALID_CITY_CODE
     */
    public static CityCode fromPath(String value) {
        try {
            return new CityCode(value);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(ErrorCode.INVALID_CITY_CODE, "路径中的城市代码无效");
        }
    }

    private static String normalizeHost(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        return normalized.endsWith(".") ? normalized.substring(0, normalized.length() - 1) : normalized;
    }
}
