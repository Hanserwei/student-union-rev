package com.studentunion.telegrambot.client;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.response.MockRestResponseCreators;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.telegrambot.banner.BannerCardRenderer;
import com.studentunion.telegrambot.banner.BannerProperties;
import com.studentunion.telegrambot.banner.BannerSpec;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.testsupport.BotTestOperators;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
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
    private static final String PHOTO = """
            {"ok":true,"result":{"message_id":2,"chat":{"id":7,"type":"private"},"date":123,
            "photo":[{"file_id":"ignored","width":1200,"height":460}],"caption":"工作台"}}
            """;
    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 13, 10, 26, 10};
    private static final InlineKeyboardMarkup KEYBOARD = new InlineKeyboardMarkup(
            List.of(List.of(new InlineKeyboardButton("刷新", "cb:abc", null))));
    private static final TelegramPhoto CARD = new TelegramPhoto(PNG, "banner.png", "<b>工作台</b>", "HTML", KEYBOARD);
    private static final TelegramMessage ORIGINAL = new TelegramMessage(2, new TelegramChat(7, "private"), null,
            123, null, List.of(new TelegramPhotoSize(1200, 460)));

    private final TelegramBotProperties config = properties(Map.of(
            "app.telegram-bot.enabled", "true", "app.telegram-bot.bot-token", TOKEN));
    private final RestClient.Builder builder = RestClient.builder().baseUrl(ORIGIN);
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final TelegramApiClient api = new RestClientTelegramApiClient(builder.build(), builder.build(),
            Clock.systemUTC(),
            JsonMapper.builder().build(), config);

    @Test
    @DisplayName("图片表单含原始 PNG 文件、UTF-8 配文和 JSON 键盘，解析时仅保留照片尺寸")
    void sendsPng() {
        server.expect(requestTo(PATH + "sendPhoto")).andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(request -> {
                    String form = multipart((MockClientHttpRequest) request);
                    assertThat(form).contains("name=\"photo\"; filename=\"banner.png\"", "name=\"caption\"",
                            "<b>工作台</b>", "name=\"parse_mode\"", "HTML").doesNotContain("message_id");
                }).andRespond(withSuccess(PHOTO, MediaType.APPLICATION_JSON));

        TelegramMessage response = api.sendPhoto(7, CARD);

        assertThat(response.hasPhoto()).isTrue();
        assertThat(response.photo()).containsExactly(new TelegramPhotoSize(1200, 460));
        server.verify();
    }

    @Test
    @DisplayName("请求体上传完成后读取响应超时，卡片出口不再发出第二个 HTTP 请求")
    void photoTimeoutAfterUpload() {
        BannerSpec spec = mock();
        BannerCardRenderer renderer = mock();
        when(renderer.render(spec)).thenReturn(PNG);
        var presenter = new BotCardPresenter(api, mock(), new BannerProperties(true, null), renderer);
        server.expect(requestTo(PATH + "sendPhoto"))
                .andExpect(request -> assertThat(multipart((MockClientHttpRequest) request)).contains("banner.png"))
                .andRespond(_ -> {
                    throw new SocketTimeoutException("回执超时");
                });

        assertThatThrownBy(() -> presenter.home(BotTestOperators.operator(7), null,
                new TelegramText("工作台", null, KEYBOARD), spec))
                .isInstanceOfSatisfying(TelegramApiException.class, error -> assertThat(error.statusCode()).isZero());

        server.verify();
    }

    @Test
    @DisplayName("换图时媒体 JSON 引用同表单的 banner 附件，沿用原消息编号")
    void replacesMedia() {
        server.expect(requestTo(PATH + "editMessageMedia"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(request -> {
                    String form = multipart((MockClientHttpRequest) request);
                    assertThat(form).contains("name=\"banner\"; filename=\"banner.png\"", "name=\"message_id\"",
                            "\r\n\r\n2\r\n", "name=\"media\"", "\"media\":\"attach://banner\"", "\"type\":\"photo\"",
                            "\"caption\":\"<b>工作台</b>\"", "\"parse_mode\":\"HTML\"");
                }).andRespond(withSuccess(PHOTO, MediaType.APPLICATION_JSON));

        assertThat(api.editMessageMedia(ORIGINAL, CARD).hasPhoto()).isTrue();
        server.verify();
    }

    @Test
    @DisplayName("配文更新仅发送 JSON，不重复上传同一张图")
    void editsPhotoCaption() {
        server.expect(requestTo(PATH + "editMessageCaption")).andExpect(content().json("""
                {"chat_id":7,"message_id":2,"caption":"翻页","parse_mode":"HTML","reply_markup":
                {"inline_keyboard":[[{"text":"刷新","callback_data":"cb:abc"}]]}}
                """, JsonCompareMode.STRICT)).andRespond(withSuccess(PHOTO, MediaType.APPLICATION_JSON));

        api.editMessageCaption(ORIGINAL, new TelegramText("翻页", "HTML", KEYBOARD));

        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"editMessageText", "editMessageMedia", "editMessageCaption"})
    @DisplayName("重复编辑的 400 回执返回原消息")
    void acceptsIdenticalEdits(String method) {
        server.expect(requestTo(PATH + method)).andRespond(MockRestResponseCreators.withStatus(HttpStatus.BAD_REQUEST)
                .body("""
                        {"ok":false,"error_code":400,"description":"Bad Request: message is not modified: identical"}
                        """));
        var text = new TelegramText("工作台", null, null);
        TelegramMessage original = "editMessageText".equals(method)
                ? new TelegramMessage(2, ORIGINAL.chat(), null, 123, "工作台")
                : ORIGINAL;

        TelegramMessage result = switch (method) {
            case "editMessageText" -> api.editMessageText(original, text);
            case "editMessageMedia" -> api.editMessageMedia(original, CARD);
            default -> api.editMessageCaption(original, text);
        };

        assertThat(result).isSameAs(original);
        server.verify();
    }

    @Test
    @DisplayName("其他 400 错误仍然抛出脱敏异常")
    void rejectsOtherErrors() {
        server.expect(requestTo(PATH + "editMessageMedia"))
                .andRespond(MockRestResponseCreators.withStatus(HttpStatus.BAD_REQUEST)
                        .body("{\"ok\":false,\"description\":\"Bad Request: private\"}"));

        assertThatThrownBy(() -> api.editMessageMedia(ORIGINAL, CARD))
                .isInstanceOf(TelegramApiException.class).hasMessageContaining("400")
                .hasMessageNotContaining("private");
    }

    @Test
    @DisplayName("超长配文不会切断表情、标签或转义实体")
    void limitsCaption() {
        String text = "<b>" + "😀".repeat(1022) + "&amp;工作台</b>";
        var photo = new TelegramPhoto(PNG, "banner.png", text, "HTML", null);

        assertThat(photo.caption()).isEqualTo("😀".repeat(1022) + "…");
        assertThat(new TelegramPhoto(PNG, "banner.png", "卡".repeat(1025), null, null).caption()).hasSize(1024);
    }

    private static String multipart(MockClientHttpRequest request) {
        assertThat(request.getBodyAsBytes()).containsSubsequence(PNG);
        String body = new String(request.getBodyAsBytes(), StandardCharsets.UTF_8);
        assertThat(body).contains("name=\"chat_id\"", "\r\n\r\n7\r\n", "image/png", "name=\"reply_markup\"",
                "\"inline_keyboard\"", "\"callback_data\":\"cb:abc\"").doesNotContain("\"url\":null");
        return body;
    }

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
                error -> {
                    assertThat(error.retryAfter()).isEqualTo(Duration.ofSeconds(30));
                    assertThat(error.localCooldown()).isFalse();
                });
        assertThat(api.coolingDown()).isTrue();
        assertThatThrownBy(() -> api.getUpdates(0)).isInstanceOfSatisfying(TelegramApiException.class,
                error -> {
                    assertThat(error.statusCode()).isEqualTo(429);
                    assertThat(error.localCooldown()).isTrue();
                });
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
