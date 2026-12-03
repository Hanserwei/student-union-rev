package com.studentunion.incentive.web.admin;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** 从相同请求样本派生各角色及 CSRF 场景，确保每次只验证一次端点调用。 */
record IncentiveOperation(HttpMethod method, String path, @Nullable String body, int success) {
    MockHttpServletRequestBuilder request() {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(method, "/api/v1/admin/incentives" + path);
        if (body != null) {
            request.contentType("application/json").content(body);
        }
        return request;
    }
}
