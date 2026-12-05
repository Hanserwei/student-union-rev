package com.studentunion.shared.web.probe;

import java.time.Instant;

/**
 * 公开探针的响应契约，提供服务运行及路由信息，排除账号和内部基础设施细节。
 *
 * @param service 探针所属服务配置的应用名称
 * @param cityCode 本次请求解析出的路由城市代码
 * @param timestamp 服务端生成该探针响应的 UTC 时间
 */
public record PingResponse(
        String service,
        String cityCode,
        Instant timestamp) {
}
