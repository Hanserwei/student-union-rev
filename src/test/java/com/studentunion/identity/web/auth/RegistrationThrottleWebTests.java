package com.studentunion.identity.web.auth;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.identity.application.auth.AuthService;
import com.studentunion.identity.web.SessionCookies;
import com.studentunion.identity.web.registration.RegistrationThrottleConfig;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = IdentityAuthController.class, properties = "app.identity.registration-rate-limit.max-attempts=1")
@Import({WebSliceTestConfig.class, TestEndpointsController.class, RegistrationThrottleConfig.class})
@DisplayName("注册入口的来源地址与限流响应")
class RegistrationThrottleWebTests {
    @Autowired MockMvc mvc;
    @MockitoBean AuthService auth;
    @MockitoBean SessionCookies cookies;

    @Test
    @DisplayName("同一连接地址的超额请求在进入注册业务之前收到 429 与等待时间")
    void returnsProblemBeforeRegistration() throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        mvc.perform(registration(csrf)).andExpect(status().isBadRequest());

        mvc.perform(registration(csrf).header("X-Forwarded-For", "192.0.2.5"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors").isArray());
        verifyNoInteractions(auth);
    }

    private static MockHttpServletRequestBuilder registration(Cookie csrf) {
        return post("/api/v1/public/auth/register").cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{}");
    }
}
