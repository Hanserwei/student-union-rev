package com.studentunion.telegrambot.client;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.response.MockRestResponseCreators;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.telegrambot.config.TelegramBotProperties;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("Telegram Bot API 协议")
class RestClientTelegramApiClientTests {
    private static final String ORIGIN = "https://example.test/telegram";
    private static final String TOKEN = "123:test-token";
    private static final String PATH = ORIGIN + "/bot" + TOKEN + "/";
    private static final String MESSAGE = """
            {"ok":true,"result":{"message_id":2,"chat":{"id":7,"type":"private"},"date":123,"text":"确认"}}
            """;
    private final TelegramBotProperties config = properties(Map.of(
            "app.telegram-bot.enabled", "true", "app.telegram-bot.bot-token", TOKEN));
    private final RestClient.Builder builder = RestClient.builder().baseUrl(ORIGIN);
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final TelegramApiClient api = new RestClientTelegramApiClient(builder.build(), builder.build(),
            Clock.systemUTC(),
            JsonMapper.builder().build(), config);

    @Test
    @DisplayName("发送内联键盘时每个按钮只携带对应的动作字段")
    void sendsKeyboard() {
        server.expect(requestTo(PATH + "sendMessage")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"chat_id":7,"parse_mode":"HTML","text":"确认",
                         "reply_markup":{"inline_keyboard":[[
                           {"text":"确认","callback_data":"cb:abc"},
                           {"text":"打开工作台","url":"https://console.example.test/"}
                         ]]}}
                        """, JsonCompareMode.STRICT))
                .andRespond(withSuccess(MESSAGE, MediaType.APPLICATION_JSON));
        var callback = new InlineKeyboardButton("确认", "cb:abc", null);
        var link = new InlineKeyboardButton("打开工作台", null, "https://console.example.test/");

        TelegramMessage message = api.sendMessage(7, new TelegramText("确认", "HTML",
                new InlineKeyboardMarkup(List.of(List.of(callback, link)))));

        assertThat(message.messageId()).isEqualTo(2);
        server.verify();
    }

    @Test
    @DisplayName("编辑使用原消息的聊天标识与消息编号")
    void editsMessage() {
        server.expect(requestTo(PATH + "editMessageText"))
                .andExpect(content().json("""
                        {"chat_id":7,"message_id":2,"text":"确认"}
                        """)).andRespond(withSuccess(MESSAGE, MediaType.APPLICATION_JSON));
        var original = new TelegramMessage(2, new TelegramChat(7, "private"), null, 123, "原文");

        assertThat(api.editMessageText(original, new TelegramText("确认", null, null)).text()).isEqualTo("确认");
        server.verify();
    }

    @Test
    @DisplayName("点击确认发送原始查询标识并正确解析布尔回执")
    void confirmsCallback() {
        server.expect(requestTo(PATH + "answerCallbackQuery"))
                .andExpect(content().json("""
                        {"callback_query_id":"q","text":"已处理"}
                        """)).andRespond(withSuccess("{\"ok\":true,\"result\":true}", MediaType.APPLICATION_JSON));

        api.answerCallbackQuery(new TelegramCallbackQuery("q", new TelegramUser(7, false, null), null, null), "已处理");

        server.verify();
    }

    @Test
    @DisplayName("长轮询按配置提交起点和超时，回调投影忽略未使用字段")
    void pollsUpdates() {
        server.expect(requestTo(PATH + "getUpdates"))
                .andExpect(content().json("""
                        {"offset":98,"timeout":30,"limit":100,"allowed_updates":["message","callback_query"]}
                        """))
                .andRespond(withSuccess("""
                        {"ok":true,"result":[{"update_id":99,"callback_query":{"id":"q","data":"cb:t",
                         "chat_instance":"external","from":{"id":7,"is_bot":true,"first_name":"test"}}}]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(api.getUpdates(98)).containsExactly(new TelegramUpdate(99, null,
                new TelegramCallbackQuery("q", new TelegramUser(7, true, null), null, "cb:t")));
        server.verify();
    }

    @Test
    @DisplayName("HTTP 失败不把含令牌的路径或上游响应带入异常链")
    void sanitizesTransportFailure() {
        server.expect(requestTo(PATH + "getUpdates")).andRespond(withServerError().body("private-body"));

        assertThatThrownBy(() -> api.getUpdates(0)).isInstanceOf(TelegramApiException.class)
                .hasMessageContaining("500").hasMessageNotContaining(TOKEN)
                .hasMessageNotContaining("private-body").hasNoCause();
    }

    @Test
    @DisplayName("HTTP 200 仍需检查 Telegram 的 ok 标志")
    void checksEnvelope() {
        server.expect(requestTo(PATH + "getUpdates"))
                .andRespond(withSuccess("{\"ok\":false,\"description\":\"private\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> api.getUpdates(0)).isInstanceOf(TelegramApiException.class)
                .hasMessageNotContaining("private").hasNoCause();
    }

    @Test
    @DisplayName("回调容量按 UTF-8 字节限制")
    void rejectsOversizedButton() {
        assertThatThrownBy(() -> new InlineKeyboardButton("按钮", "中".repeat(22), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("限流保留等待秒数且抑制同一客户端的立即重试")
    void observesRetryAfter() {
        server.expect(requestTo(PATH + "getUpdates"))
                .andRespond(MockRestResponseCreators
                        .withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .body("{\"ok\":false,\"parameters\":{\"retry_after\":30}}"));
        assertThatThrownBy(() -> api.getUpdates(0)).isInstanceOfSatisfying(TelegramApiException.class,
                error -> assertThat(error.retryAfter()).isEqualTo(Duration.ofSeconds(30)));
        assertThatThrownBy(() -> api.getUpdates(0)).isInstanceOfSatisfying(TelegramApiException.class,
                error -> assertThat(error.statusCode()).isEqualTo(429));
        server.verify();
    }

    @Test
    @DisplayName("按码点拆分长文本，保留所有非空正文")
    void splitsLongText() {
        String message = "树".repeat(4095) + "🌲" + "下一页";
        assertThat(TelegramText.pages(message)).containsExactly("树".repeat(4095) + "🌲", "下一页");
    }

    @Test
    @DisplayName("响应信封限流且缺少等待值时，按轮询退避配置保守等待")
    void fallsBackOnMissingRetryAfter() {
        server.expect(requestTo(PATH + "getUpdates")).andRespond(withSuccess(
                "{\"ok\":false,\"error_code\":429}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> api.getUpdates(0)).isInstanceOfSatisfying(TelegramApiException.class, error -> {
            assertThat(error.statusCode()).isEqualTo(429);
            assertThat(error.retryAfter()).isEqualTo(config.polling().retryDelay());
        });
    }
}
