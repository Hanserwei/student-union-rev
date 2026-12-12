package com.studentunion.telegrambot.client;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.telegrambot.config.PollingProperties;
import com.studentunion.telegrambot.config.TelegramBotProperties;

/** Bot API 的 JSON 适配器，统一检查 HTTP 状态与 Telegram 响应信封。 */
public final class RestClientTelegramApiClient implements TelegramApiClient {
    private final RestClient client;
    private final RestClient pollingClient;
    private final AtomicReference<Instant> resumeAt = new AtomicReference<>(Instant.EPOCH);
    private final Clock clock;
    private final JsonMapper json;
    private final TelegramBotProperties properties;

    /** 使用专属 HTTP 客户端，避免站内 Cookie 或公共拦截器流入出站请求。 */
    RestClientTelegramApiClient(RestClient client, RestClient pollingClient, Clock clock, JsonMapper json,
            TelegramBotProperties properties) {
        this.client = client;
        this.pollingClient = pollingClient;
        this.clock = clock;
        this.json = json;
        this.properties = properties;
    }

    @Override
    public TelegramMessage sendMessage(long chatId, TelegramText content) {
        return call("sendMessage", messageBody(chatId, content), json.readerFor(TelegramMessage.class));
    }

    @Override
    public TelegramMessage editMessageText(TelegramMessage original, TelegramText content) {
        Map<String, Object> body = messageBody(original.chat().id(), content);
        body.put("message_id", original.messageId());
        return call("editMessageText", body, json.readerFor(TelegramMessage.class));
    }

    @Override
    public void answerCallbackQuery(TelegramCallbackQuery query, @Nullable String notice) {
        Map<String, Object> body = new HashMap<>();
        body.put("callback_query_id", query.id());
        if (notice != null) {
            body.put("text", notice);
        }
        if (!Boolean.TRUE.equals(call("answerCallbackQuery", body, json.readerFor(Boolean.class)))) {
            throw new TelegramApiException("answerCallbackQuery");
        }
    }

    @Override
    public List<TelegramUpdate> getUpdates(long offset) {
        PollingProperties polling = properties.polling();
        return call("getUpdates", Map.of("offset", offset, "limit", polling.limit(),
                "timeout", polling.timeout().toSeconds(), "allowed_updates", List.of("message", "callback_query")),
                json.readerForListOf(TelegramUpdate.class));
    }

    private static Map<String, Object> messageBody(long chatId, TelegramText content) {
        Map<String, Object> body = new HashMap<>();
        body.put("chat_id", chatId);
        body.put("text", content.text());
        if (content.parseMode() != null) {
            body.put("parse_mode", content.parseMode());
        }
        InlineKeyboardMarkup markup = content.replyMarkup();
        if (markup != null) {
            var rows = markup.inlineKeyboard().stream()
                    .map(row -> row.stream().map(RestClientTelegramApiClient::buttonBody).toList())
                    .toList();
            body.put("reply_markup", Map.of("inline_keyboard", rows));
        }
        return body;
    }

    /** Telegram 要求省略未使用的动作字段，回调按钮携带空 URL 会被拒绝。 */
    private static Map<String, String> buttonBody(InlineKeyboardButton button) {
        String callback = button.callbackData();
        if (callback != null) {
            return Map.of("text", button.text(), "callback_data", callback);
        }
        return Map.of("text", button.text(), "url", Objects.requireNonNull(button.url()));
    }

    /** 只允许固定方法名。用字节传输避免 HTTP 客户端在调试级别输出交互内容。 */
    private <T> T call(String method, Map<String, Object> body, ObjectReader reader) {
        if (!properties.enabled() || properties.botToken().isBlank()) {
            throw new TelegramApiException(method);
        }
        Duration remaining = Duration.between(clock.instant(), resumeAt.get());
        if (remaining.isPositive()) {
            throw new TelegramApiException(method, 429, remaining);
        }
        RestClient endpoint = "getUpdates".equals(method) ? pollingClient : client;
        try {
            byte[] response = endpoint.post()
                    .uri(builder -> builder.pathSegment("bot" + properties.botToken(), method).build())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsBytes(body)).retrieve().body(byte[].class);
            JsonNode envelope = response == null ? null : json.readTree(response);
            if (envelope == null || !envelope.path("ok").booleanValueOpt().orElse(false)
                    || !envelope.hasNonNull("result")) {
                throw failure(method, 0, envelope);
            }
            return reader.readValue(envelope.get("result"));
        } catch (RestClientResponseException rejected) {
            JsonNode details;
            try {
                details = json.readTree(rejected.getResponseBodyAsByteArray());
            } catch (JacksonException ignored) {
                details = null;
            }
            throw failure(method, rejected.getStatusCode().value(), details);
        } catch (RestClientException | JacksonException | IllegalArgumentException failure) {
            // 原始异常可能携带含密钥的 URL，不能作为 cause 进入全局日志。
            throw new TelegramApiException(method);
        }
    }

    /** 丢弃正文和 URL。所有并发调用共享限流截止点，后到的短等待不能缩短已知窗口。 */
    private TelegramApiException failure(String method, int status,
            @Nullable JsonNode envelope) {
        int code = status == 0 && envelope != null ? envelope.path("error_code").intValue(0) : status;
        Duration wait = Duration.ZERO;
        if (code == 429) {
            long seconds = envelope == null ? 0 : envelope.path("parameters").path("retry_after").longValue(0);
            wait = seconds > 0 && seconds <= Integer.MAX_VALUE
                    ? Duration.ofSeconds(seconds)
                    : properties.polling().retryDelay();
            resumeAt.accumulateAndGet(clock.instant().plus(wait), (left, right) -> left.isAfter(right) ? left : right);
        }
        return new TelegramApiException(method, code, wait);
    }
}
