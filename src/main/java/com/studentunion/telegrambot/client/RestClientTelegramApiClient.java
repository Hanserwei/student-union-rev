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
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.telegrambot.config.PollingProperties;
import com.studentunion.telegrambot.config.TelegramBotProperties;

/** Bot API 的 JSON 与图片表单适配器，统一检查 HTTP 状态与 Telegram 响应信封。 */
final class RestClientTelegramApiClient implements TelegramApiClient {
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
    public boolean coolingDown() {
        return clock.instant().isBefore(resumeAt.get());
    }

    @Override
    public TelegramMessage sendMessage(long chatId, TelegramText content) {
        return call("sendMessage", messageBody(chatId, content), json.readerFor(TelegramMessage.class));
    }

    @Override
    public TelegramMessage editMessageText(TelegramMessage original, TelegramText content) {
        Map<String, Object> body = messageBody(original.chat().id(), content);
        body.put("message_id", original.messageId());
        return call("editMessageText", body, json.readerFor(TelegramMessage.class), original);
    }

    @Override
    public TelegramMessage sendPhoto(long chatId, TelegramPhoto content) {
        MultiValueMap<String, Object> form = photoForm(chatId, content, "photo");
        form.add("caption", content.caption());
        if (content.parseMode() != null) {
            form.add("parse_mode", content.parseMode());
        }
        return call("sendPhoto", form, json.readerFor(TelegramMessage.class));
    }

    @Override
    public TelegramMessage editMessageMedia(TelegramMessage original, TelegramPhoto content) {
        MultiValueMap<String, Object> form = photoForm(original.chat().id(), content, "banner");
        form.add("message_id", Long.toString(original.messageId()));
        Map<String, String> media = new HashMap<>();
        media.put("type", "photo");
        media.put("media", "attach://banner");
        media.put("caption", content.caption());
        if (content.parseMode() != null) {
            media.put("parse_mode", content.parseMode());
        }
        form.add("media", json.writeValueAsString(media));
        return call("editMessageMedia", form, json.readerFor(TelegramMessage.class), original);
    }

    @Override
    public TelegramMessage editMessageCaption(TelegramMessage original, TelegramText content) {
        Map<String, Object> body = messageBody(original.chat().id(), content);
        body.put("message_id", original.messageId());
        body.remove("text");
        body.put("caption", TelegramPhoto.limit(content.text(), content.parseMode()));
        return call("editMessageCaption", body, json.readerFor(TelegramMessage.class), original);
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

    /** 表单只上传内存中的新 PNG。Telegram 按文件名区分文件和普通字段。 */
    private MultiValueMap<String, Object> photoForm(long chatId, TelegramPhoto content, String part) {
        var form = new LinkedMultiValueMap<String, Object>();
        form.add("chat_id", Long.toString(chatId));
        form.add(part, new ByteArrayResource(content.pngBytes()) {
            @Override
            public String getFilename() {
                return content.filename();
            }
        });
        if (content.replyMarkup() != null) {
            form.add("reply_markup", json.writeValueAsString(keyboard(content.replyMarkup())));
        }
        return form;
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
            body.put("reply_markup", keyboard(markup));
        }
        return body;
    }

    private static Map<String, Object> keyboard(InlineKeyboardMarkup markup) {
        return Map.of("inline_keyboard", markup.inlineKeyboard().stream()
                .map(row -> row.stream().map(RestClientTelegramApiClient::buttonBody).toList())
                .toList());
    }

    /** Telegram 要求省略未使用的动作字段，回调按钮携带空 URL 会被拒绝。 */
    private static Map<String, String> buttonBody(InlineKeyboardButton button) {
        String callback = button.callbackData();
        if (callback != null) {
            return Map.of("text", button.text(), "callback_data", callback);
        }
        return Map.of("text", button.text(), "url", Objects.requireNonNull(button.url()));
    }

    private <T> T call(String method, Object body, ObjectReader reader) {
        return call(method, body, reader, null);
    }

    /** 仅编辑请求提供原消息。重复编辑视为已达目标，其余错误仍服从统一脱敏与限流策略。 */
    private <T> T call(String method, Object body, ObjectReader reader, @Nullable T original) {
        if (!properties.enabled() || properties.botToken().isBlank()) {
            throw new TelegramApiException(method);
        }
        Duration remaining = Duration.between(clock.instant(), resumeAt.get());
        if (remaining.isPositive()) {
            throw TelegramApiException.deferred(method, remaining);
        }
        RestClient endpoint = "getUpdates".equals(method) ? pollingClient : client;
        try {
            boolean multipart = body instanceof MultiValueMap<?, ?>;
            byte[] response = endpoint.post()
                    .uri(builder -> builder.pathSegment("bot" + properties.botToken(), method).build())
                    .contentType(multipart ? MediaType.MULTIPART_FORM_DATA : MediaType.APPLICATION_JSON)
                    .body(multipart ? body : json.writeValueAsBytes(body)).retrieve().body(byte[].class);
            return decode(method, response, reader, original);
        } catch (RestClientResponseException rejected) {
            return rejected(method, rejected, original);
        } catch (RestClientException | JacksonException | IllegalArgumentException failure) {
            // 原始异常可能携带含密钥的 URL，不能作为 cause 进入全局日志。
            throw new TelegramApiException(method);
        }
    }

    /** HTTP 成功仍须检查 Telegram 信封，只有重复编辑能以原消息作为成功回执。 */
    private <T> T decode(String method, byte @Nullable [] response, ObjectReader reader, @Nullable T original) {
        JsonNode envelope = response == null ? null : json.readTree(response);
        if (envelope != null && envelope.path("ok").booleanValueOpt().orElse(false)
                && envelope.hasNonNull("result")) {
            return reader.readValue(envelope.get("result"));
        }
        return rejected(method, 0, envelope, original);
    }

    /** 非成功 HTTP 响应可能没有 JSON 正文，此时保留状态码以便限流和退避判断。 */
    private <T> T rejected(String method, RestClientResponseException response, @Nullable T original) {
        JsonNode details;
        try {
            details = json.readTree(response.getResponseBodyAsByteArray());
        } catch (JacksonException ignored) {
            details = null;
        }
        return rejected(method, response.getStatusCode().value(), details, original);
    }

    private <T> T rejected(String method, int status, @Nullable JsonNode details, @Nullable T original) {
        if (original != null && unchanged(status, details)) {
            return original;
        }
        throw failure(method, status, details);
    }

    private static boolean unchanged(int status, @Nullable JsonNode envelope) {
        return envelope != null && (status == 0 ? envelope.path("error_code").intValue(0) : status) == 400
                && envelope.path("description").stringValue("").contains("message is not modified");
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
