package com.studentunion.shared.web.testsupport;

import java.util.Objects;

import jakarta.servlet.http.Cookie;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static com.studentunion.shared.web.testsupport.TestEndpointsController.CITY;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 通过真实的安全 GET 请求获取 CSRF Cookie，供需要合法写请求的切片测试复用。
 */
public final class CsrfTestTokens {

    /** Spring Security SPA 配置签发的 CSRF Cookie 名称。 */
    public static final String COOKIE_NAME = "XSRF-TOKEN";
    /** 浏览器回传 CSRF Token 的请求头。 */
    public static final String HEADER_NAME = "X-XSRF-TOKEN";

    private CsrfTestTokens() {
    }

    /**
     * 使用实际安全过滤链签发 CSRF Cookie，保留生产 CSRF Token 仓储的行为。
     *
     * @param mvc 当前测试的 MockMvc
     * @return 服务端签发的 CSRF Cookie
     * @throws Exception GET 请求执行失败或未签发 Cookie
     */
    public static Cookie issue(MockMvc mvc) throws Exception {
        return issue(mvc, CITY);
    }

    /** 将切片探针签发的 Cookie 和对应请求头一起加入写请求，走生产 SPA 校验流程。 */
    public static MockHttpServletRequestBuilder withToken(MockMvc mvc, MockHttpServletRequestBuilder request) throws Exception {
        Cookie token = issue(mvc);
        return request.cookie(token).header(HEADER_NAME, token.getValue());
    }

    /** 允许完整上下文通过生产探针获取 Cookie，切片仍使用测试控制器。 */
    public static Cookie issue(MockMvc mvc, String publicPath) throws Exception {
        MvcResult result = mvc.perform(get(publicPath))
                .andExpect(status().isOk())
                .andExpect(cookie().exists(COOKIE_NAME))
                .andReturn();
        return Objects.requireNonNull(result.getResponse().getCookie(COOKIE_NAME));
    }
}
