package com.studentunion.telegrambot.transport;

import java.io.IOException;
import java.util.Enumeration;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ContentTooLargeException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.web.IntegrationRoutes;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.config.TelegramBotMode;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.TelegramUpdateDispatcher;

/** 服务间投递独立于浏览器 API，不在前端会话与 CSRF 契约中公开。 */
@Hidden
@RestController
class TelegramWebhookController {
    // Telegram 更新仅含 JSON 元数据，独立于媒体表单上传的容量配置。
    static final int MAX_BYTES = 1024 * 1024;
    private final boolean enabled;
    private final WebhookSecretVerifier verifier;
    private final JsonMapper json;
    private final TelegramUpdateDispatcher dispatcher;

    TelegramWebhookController(TelegramBotProperties properties, JsonMapper json, TelegramUpdateDispatcher dispatcher) {
        this.enabled = properties.enabled() && properties.mode() == TelegramBotMode.WEBHOOK;
        this.verifier = new WebhookSecretVerifier(properties.webhook().secretToken());
        this.json = json;
        this.dispatcher = dispatcher;
    }

    /** 在读取正文之前校验唯一密钥头，成功分发后才向 Telegram 返回 200。 */
    @PostMapping(IntegrationRoutes.TELEGRAM_WEBHOOK)
    void receive(HttpServletRequest request) throws IOException {
        if (!enabled || !verifier.configured()) {
            throw new ResourceNotFoundException("未找到该入口");
        }
        Enumeration<String> headers = request.getHeaders(WebhookSecretVerifier.HEADER);
        if (!headers.hasMoreElements() || !verifier.matches(headers.nextElement()) || headers.hasMoreElements()) {
            throw new ForbiddenException("Webhook 身份验证失败");
        }

        TelegramUpdate update;
        try {
            byte[] body = request.getInputStream().readNBytes(MAX_BYTES + 1);
            if (body.length > MAX_BYTES) {
                throw new ContentTooLargeException("Telegram 更新不能超过 1 MiB");
            }
            update = json.readValue(body, TelegramUpdate.class);
        } catch (JacksonException invalid) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Telegram 更新格式无效");
        }
        if (update == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "缺少 Telegram 更新");
        }
        dispatcher.dispatch(update);
    }
}
