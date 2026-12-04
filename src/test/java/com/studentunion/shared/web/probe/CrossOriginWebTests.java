package com.studentunion.shared.web.probe;

import java.util.Objects;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.TestEndpointsController.VALIDATION;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = SystemHealthController.class, properties = "app.cors.allowed-origins[0]=https://admin.example.org")
@Import({WebSliceTestConfig.class, TestEndpointsController.class})
@DisplayName("带凭证的跨子域 SPA 联调")
class CrossOriginWebTests {
    private static final String FRONT = "https://admin.example.org";
    @Autowired MockMvc mvc;

    @Test
    @DisplayName("白名单源可以预检带 CSRF 和城市头的写操作")
    void preflight() throws Exception {
        mvc.perform(options("/api/v1/admin/users").header(HttpHeaders.ORIGIN, FRONT)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PATCH")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Content-Type,X-XSRF-TOKEN,X-City-Code"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONT))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, containsString("PATCH")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, containsString("X-XSRF-TOKEN")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, containsString("X-City-Code")));
    }

    @Test
    @DisplayName("他站 Origin 无权取得响应或 CSRF 凭据")
    void rejectsUnknownOrigin() throws Exception {
        mvc.perform(get("/api/v1/public/ping").header(HttpHeaders.ORIGIN, "https://other.example.org"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.traceId").isString())
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(jsonPath("$.fieldErrors").isArray())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN))
                .andExpect(header().doesNotExist(CsrfTestTokens.HEADER_NAME));
    }

    @Test
    @DisplayName("白名单源的写入仍需回传 CSRF 令牌")
    void requiresCsrfFromAllowedOrigin() throws Exception {
        mvc.perform(post(VALIDATION).header(HttpHeaders.ORIGIN, FRONT)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"value\":\"ok\"}"))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONT))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("独立子域通过探针握手后可在保留 CSRF 防护的写接口回传令牌")
    void submitsFromSiblingOrigin() throws Exception {
        MockHttpServletResponse ping = mvc.perform(get("/api/v1/public/ping").header(HttpHeaders.ORIGIN, FRONT))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, containsString("X-Request-Id")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, containsString(CsrfTestTokens.HEADER_NAME)))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")).andReturn().getResponse();
        Cookie token = Objects.requireNonNull(ping.getCookie(CsrfTestTokens.COOKIE_NAME));

        mvc.perform(post(VALIDATION).header(HttpHeaders.ORIGIN, FRONT).cookie(token)
                        .header(CsrfTestTokens.HEADER_NAME, Objects.requireNonNull(ping.getHeader(CsrfTestTokens.HEADER_NAME)))
                        .contentType("application/json").content("{\"value\":\"ok\"}"))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONT));
    }
}
