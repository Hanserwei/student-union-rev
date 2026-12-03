package com.studentunion.identity.infrastructure.captcha;

import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

import com.studentunion.identity.application.auth.HumanVerificationPort;
import com.studentunion.identity.application.auth.RegistrationChallenge;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.error.ServiceUnavailableException;

/** 仅接受供应商确认为注册动作的凭证。失败响应不携带供应商原文或注册令牌。 */
final class TurnstileVerifier implements HumanVerificationPort {
    private final RestClient client;
    private final String secret;

    TurnstileVerifier(RestClient client, String secret) {
        this.client = client;
        this.secret = secret;
    }

    /** @throws ServiceUnavailableException 无法取得可信校验响应时，注册不写库 */
    @Override
    public void verifyRegistration(@Nullable String token, String clientIp) {
        if (token == null || token.isBlank() || token.length() > 2048) {
            throw rejected();
        }
        JsonNode result;
        try {
            result = client.post().uri("/turnstile/v0/siteverify").contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("secret", secret, "response", token, "remoteip", clientIp))
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException unavailable) {
            // 上游异常可能包含响应、请求体或其他敏感诊断信息，不传入通用异常日志。
            throw new ServiceUnavailableException("人机验证服务暂不可用，请稍后重试");
        }
        if (result == null || !result.path("success").isBoolean()) {
            throw new ServiceUnavailableException("人机验证服务响应无效，请稍后重试");
        }
        for (JsonNode code : result.path("error-codes")) {
            if ("invalid-input-secret".equals(code.asString()) || "missing-input-secret".equals(code.asString())
                    || "internal-error".equals(code.asString())) {
                throw new ServiceUnavailableException("人机验证服务暂不可用，请稍后重试");
            }
        }
        if (!result.path("success").asBoolean() || !RegistrationChallenge.ACTION.equals(result.path("action").asString(""))) {
            throw rejected();
        }
    }

    private static BusinessException rejected() {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, "请重新完成人机验证");
    }
}
