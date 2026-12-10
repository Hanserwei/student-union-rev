package com.studentunion.shared.web.testsupport;

import java.util.Objects;

import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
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
    public static MockHttpServletRequestBuilder withToken(MockMvc mvc, MockHttpServletRequestBuilder request)
            throws Exception {
        Cookie token = issue(mvc);
        return request.cookie(token).header(HEADER_NAME, token.getValue());
    }

    /**
     * 在完整应用的公开探针上取得 SPA 凭据，按调用方指定的身份、路径和正文执行 JSON 写请求。
     * @param mvc 经过应用安全过滤链的测试客户端
     * @param request 已具备场景所需身份及城市的写请求
     * @param json 按 HTTP 契约准备的 JSON 正文
     * @return 供调用方断言状态与响应的请求结果
     * @throws Exception 握手或写请求执行失败
     */
    public static ResultActions writeJson(MockMvc mvc, MockHttpServletRequestBuilder request, String json)
            throws Exception {
        Cookie token = issue(mvc, "/api/v1/public/ping");
        return mvc.perform(request.cookie(token).header(HEADER_NAME, token.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(json));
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
