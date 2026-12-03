package com.studentunion.identity.infrastructure.captcha;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ServiceUnavailableException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("注册挑战服务端复核")
class TurnstileVerifierTests {
    private static final String ORIGIN = "https://challenges.cloudflare.com";
    private final RestClient.Builder client = RestClient.builder().baseUrl(ORIGIN);
    private final MockRestServiceServer upstream = MockRestServiceServer.bindTo(client).build();
    private final TurnstileVerifier verifier = new TurnstileVerifier(client.build(), "test-secret");

    @Test
    @DisplayName("成功响应必须属于注册动作")
    void acceptsRegistration() {
        upstream.expect(requestTo(ORIGIN + "/turnstile/v0/siteverify")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"secret":"test-secret","response":"test-response","remoteip":"127.0.0.1"}
                        """))
                .andRespond(withSuccess("""
                        {"success":true,"action":"register"}
                        """, MediaType.APPLICATION_JSON));

        verifier.verifyRegistration("test-response", "127.0.0.1");
        upstream.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"success\":false}", "{\"success\":true,\"action\":\"other\"}"})
    @DisplayName("供应商拒绝或动作不匹配时不接受注册")
    void rejectsInvalidResult(String reply) {
        upstream.expect(requestTo(ORIGIN + "/turnstile/v0/siteverify"))
                .andRespond(withSuccess(reply, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> verifier.verifyRegistration("token", "127.0.0.1"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("供应商密钥失效时返回依赖不可用")
    void reportsProviderMisconfiguration() {
        upstream.expect(requestTo(ORIGIN + "/turnstile/v0/siteverify")).andRespond(withSuccess(
                "{\"success\":false,\"error-codes\":[\"invalid-input-secret\"]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> verifier.verifyRegistration("token", "127.0.0.1"))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("上游不可用时保留重试语义并屏蔽其响应")
    void reportsUnavailable() {
        upstream.expect(requestTo(ORIGIN + "/turnstile/v0/siteverify")).andRespond(withServerError());
        assertThatThrownBy(() -> verifier.verifyRegistration("token", "127.0.0.1"))
                .isInstanceOf(ServiceUnavailableException.class);
    }
}
