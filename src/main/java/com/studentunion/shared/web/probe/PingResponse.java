package com.studentunion.shared.web.probe;

import java.time.Instant;

/**
 * 公开探针的响应契约，提供服务运行及路由信息，排除账号和内部基础设施细节。
 *
 * @param service 应用服务名称
 * @param cityCode 当前请求的路由城市
 * @param timestamp 共享 UTC 时钟给出的响应时间
 */
public record PingResponse(String service, String cityCode, Instant timestamp) {
}
