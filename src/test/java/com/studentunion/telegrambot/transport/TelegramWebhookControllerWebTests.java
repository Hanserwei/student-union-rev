package com.studentunion.telegrambot.transport;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.security.RequestAuthenticator;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.TelegramUpdateDispatcher;

import static com.studentunion.shared.web.IntegrationRoutes.TELEGRAM_WEBHOOK;
import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static com.studentunion.shared.web.testsupport.CsrfTestTokens.COOKIE_NAME;
import static com.studentunion.shared.web.testsupport.ProblemAssertions.expectProblem;
import static com.studentunion.telegrambot.transport.WebhookSecretVerifier.HEADER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TelegramWebhookController.class)
@EnableConfigurationProperties(TelegramBotProperties.class)
@Import(WebSliceTestConfig.class)
@ActiveProfiles("test")
@DisplayName("Telegram 独立 Webhook 安全链")
class TelegramWebhookControllerWebTests {
    private static final String SECRET = "example_secret";
    private static final String UPDATE = """
            {"update_id":42,"message":{"message_id":17,"date":1770000000,"from":{"id":4312345678,"is_bot":false,
             "language_code":"zh"},"chat":{"id":4312345678,"type":"private"},"text":"/start","entities":[]}}
            """;

    @Autowired
    MockMvc mvc;
    @MockitoBean
    TelegramUpdateDispatcher dispatcher;
    @MockitoBean
    RequestAuthenticator sessions;

    @Test
    @DisplayName("默认关闭时即使携带请求头也返回 404")
    void disabled() throws Exception {
        expectProblem(mvc, post(TELEGRAM_WEBHOOK).header(HEADER, SECRET),
                HttpStatus.NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND);

        verifyNoInteractions(dispatcher, sessions);
    }

    @Nested
    @TestPropertySource(properties = {"app.telegram-bot.enabled=true", "app.telegram-bot.mode=polling",
            "app.telegram-bot.bot-token=example", "app.telegram-bot.webhook.secret-token=" + SECRET})
    @DisplayName("轮询模式")
    class Polling {
        @Test
        @DisplayName("配置正确密钥时也不同时开启 Webhook")
        void keepsWebhookClosed() throws Exception {
            expectProblem(mvc, post(TELEGRAM_WEBHOOK).header(HEADER, SECRET).content(UPDATE),
                    HttpStatus.NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND);

            verifyNoInteractions(dispatcher, sessions);
        }
    }

    @Nested
    @TestPropertySource(properties = {"app.telegram-bot.enabled=true", "app.telegram-bot.bot-token=test",
            "app.telegram-bot.webhook.secret-token="})
    @DisplayName("未配置 Webhook 密钥")
    class Unconfigured {
        @Test
        @DisplayName("拒绝空密钥且不读取正文")
        void closed() throws Exception {
            expectProblem(mvc, post(TELEGRAM_WEBHOOK).header(HEADER, ""),
                    HttpStatus.NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND);

            verifyNoInteractions(dispatcher, sessions);
        }
    }

    @Nested
    @TestPropertySource(properties = {"app.telegram-bot.enabled=true", "app.telegram-bot.bot-token=example",
            "app.telegram-bot.webhook.secret-token=" + SECRET})
    @DisplayName("启用带密钥的 Webhook")
    class Enabled {
        @Test
        @DisplayName("合法请求无需 CSRF，忽略城市头与浏览器身份并正确解码 Telegram 字段")
        void dispatchesOnce() throws Exception {
            mvc.perform(post(TELEGRAM_WEBHOOK).header(HEADER, SECRET).header(CITY_HEADER, "!!")
                    .cookie(new Cookie("session", "ignored")).contentType(MediaType.APPLICATION_JSON).content(UPDATE))
                    .andExpect(status().isOk())
                    .andExpect(cookie().doesNotExist(COOKIE_NAME))
                    .andExpect(result -> assertThat(result.getRequest().getSession(false)).isNull());

            ArgumentCaptor<TelegramUpdate> update = ArgumentCaptor.forClass(TelegramUpdate.class);
            verify(dispatcher).dispatch(update.capture());
            assertThat(update.getValue().updateId()).isEqualTo(42);
            TelegramMessage message = update.getValue().message();
            assertThat(message.messageId()).isEqualTo(17);
            assertThat(message.text()).isEqualTo("/start");
            assertThat(message.from().id()).isEqualTo(4312345678L);
            assertThat(message.from().isBot()).isFalse();
            verifyNoInteractions(sessions);
        }

        @Test
        @DisplayName("缺少密钥时先拒绝身份，不解析错误 JSON")
        void requiresSecret() throws Exception {
            expectProblem(mvc, post(TELEGRAM_WEBHOOK).content("{"), HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN);

            verifyNoInteractions(dispatcher, sessions);
        }

        @Test
        @DisplayName("密钥不匹配不能分发更新")
        void invalidSecret() throws Exception {
            expectProblem(mvc, post(TELEGRAM_WEBHOOK).header(HEADER, "incorrect").content(UPDATE),
                    HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN);

            verifyNoInteractions(dispatcher, sessions);
        }

        @Test
        @DisplayName("重复的密钥头不能产生歧义")
        void repeatedHeader() throws Exception {
            expectProblem(mvc, post(TELEGRAM_WEBHOOK).header(HEADER, SECRET, SECRET).content(UPDATE),
                    HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN);

            verifyNoInteractions(dispatcher);
        }

        @Test
        @DisplayName("密钥有效但更新损坏时返回 400")
        void malformedUpdate() throws Exception {
            expectProblem(mvc, post(TELEGRAM_WEBHOOK).header(HEADER, SECRET).content("{"),
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED);

            verifyNoInteractions(dispatcher);
        }

        @Test
        @DisplayName("已认证的 JSON 超过容量上限时按 413 返回，分发器不接收部分更新")
        void limitsJsonSize() throws Exception {
            expectProblem(mvc, post(TELEGRAM_WEBHOOK).header(HEADER, SECRET)
                    .contentType(MediaType.APPLICATION_JSON).content(new byte[TelegramWebhookController.MAX_BYTES + 1]),
                    HttpStatus.CONTENT_TOO_LARGE, ErrorCode.CONTENT_TOO_LARGE);
            verifyNoInteractions(dispatcher);
        }

        @Test
        @DisplayName("同路径 GET 仍走浏览器认证链")
        void onlyPostIsExempt() throws Exception {
            expectProblem(mvc, get(TELEGRAM_WEBHOOK).header(HEADER, SECRET),
                    HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED);
        }

        @Test
        @DisplayName("相邻 POST 路径仍受浏览器安全链保护")
        void exactPathOnly() throws Exception {
            expectProblem(mvc, post(TELEGRAM_WEBHOOK + "/other").header(HEADER, SECRET),
                    HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN);
        }
    }
}
