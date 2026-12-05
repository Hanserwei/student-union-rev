package com.studentunion.incentive.web.admin;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 从相同请求样本派生各角色及 CSRF 场景，确保每次只验证一次端点调用。
 *
 * @param method 该激励管理操作实际使用的 HTTP 方法
 * @param path 相对激励管理根路径的资源地址
 * @param body 提交给测试端点的 JSON 请求体，空值表示请求不携带正文
 * @param success 授权且通过 CSRF 校验时该端点应返回的 HTTP 状态码
 */
record IncentiveOperation(
        HttpMethod method,
        String path,
        @Nullable String body,
        int success) {
    MockHttpServletRequestBuilder request() {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(method, "/api/v1/admin/incentives" + path);
        if (body != null) {
            request.contentType("application/json").content(body);
        }
        return request;
    }
}
