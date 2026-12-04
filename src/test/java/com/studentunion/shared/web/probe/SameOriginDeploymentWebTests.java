package com.studentunion.shared.web.probe;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SystemHealthController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class})
@DisplayName("同源反代部署的默认空跨域名单")
class SameOriginDeploymentWebTests {
    private static final String PING = "/api/v1/public/ping";
    @Autowired MockMvc mvc;

    @Test
    @DisplayName("外部源预检返回统一 403")
    void rejectsPreflight() throws Exception {
        mvc.perform(options(PING).header(HttpHeaders.ORIGIN, "https://frontend.example.org")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    @DisplayName("普通响应不授权跨域读取或向脚本公开 CSRF 令牌")
    void omitsCrossOriginPrivileges() throws Exception {
        mvc.perform(get(PING).header(HttpHeaders.ORIGIN, "https://frontend.example.org"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN))
                .andExpect(header().doesNotExist(CsrfTestTokens.HEADER_NAME));
    }

    @Test
    @DisplayName("同源反代保留浏览器公开源时仍可回传有效 CSRF")
    void keepsSameOriginProxyWrites() throws Exception {
        Cookie token = CsrfTestTokens.issue(mvc);
        mvc.perform(post(TestEndpointsController.VALIDATION).header(HttpHeaders.ORIGIN, "https://frontend.example.org")
                        .cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"ok\"}"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}
