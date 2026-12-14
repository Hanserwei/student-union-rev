package com.studentunion.telegrambot.speech;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.state.BotSpeechCounterRepository;
import com.studentunion.telegrambot.state.GroupSpeechMessage;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@DisplayName("白名单群发言采集")
class GroupSpeechCollectorTests {
    private static final String BOT = "app.telegram-bot.enabled";
    private static final String SPEECH = "app.telegram-bot.speech.enabled";
    private static final String GROUPS = "app.telegram-bot.speech.group-ids";
    private static final Instant MIDNIGHT = Instant.parse("2026-05-02T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(MIDNIGHT, ZoneOffset.UTC);
    private static final TelegramChat GROUP = new TelegramChat(-55, "group");
    private static final TelegramUser USER = new TelegramUser(4_321_123_456L, false, "外部昵称");
    private static final String BODY = "不应出现在日志里的文本";

    private final BotSpeechCounterRepository counters = mock();
    private final TelegramBotProperties settings = properties(
            Map.of(BOT, "true", "app.telegram-bot.bot-token", "test", SPEECH, "true", GROUPS, "-55,-66"));
    private final GroupSpeechCollector collector = new GroupSpeechCollector(settings, counters, CLOCK);

    @ParameterizedTest
    @ValueSource(strings = {BOT, SPEECH})
    @DisplayName("总开关和采集开关缺少任意一个均不计数")
    void requiresBothSwitches(String enabled) {
        TelegramBotProperties partial = properties(
                Map.of(enabled, "true", "app.telegram-bot.bot-token", "test", GROUPS, "-55"));

        new GroupSpeechCollector(partial, counters, CLOCK).onGroupMessage(message(GROUP));

        verifyNoInteractions(counters);
    }

    @ParameterizedTest
    @MethodSource("ignoredMessages")
    @DisplayName("忽略群外、机器人、无发送者、服务消息、空白和群指令")
    void ignoresIneligibleMessages(TelegramMessage message) {
        collector.onGroupMessage(message);

        verifyNoInteractions(counters);
    }

    @ParameterizedTest
    @ValueSource(strings = {"group", "supergroup"})
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("跨 UTC 午夜延迟到达的发言只按接收时钟计数，不记录正文或昵称")
    void usesReceptionTime(String type, CapturedOutput output) {
        TelegramMessage incoming = message(new TelegramChat(GROUP.id(), type));
        collector.onGroupMessage(incoming);

        assertThat(incoming.toString()).doesNotContain(BODY, USER.username());

        verify(counters).collect(new GroupSpeechMessage(GROUP.id(), 12, USER.id(), MIDNIGHT));
        verifyNoMoreInteractions(counters);
        assertThat(output.getAll()).doesNotContain(BODY, USER.username());
    }

    @Test
    @DisplayName("所有重投均委派持久层按群与消息号原子裁决")
    void deduplicatesWithinChat() {
        collector.onGroupMessage(message(GROUP));
        collector.onGroupMessage(message(GROUP));
        collector.onGroupMessage(message(new TelegramChat(-66, "supergroup")));

        verify(counters, times(2)).collect(new GroupSpeechMessage(-55, 12, USER.id(), MIDNIGHT));
        verify(counters).collect(new GroupSpeechMessage(-66, 12, USER.id(), MIDNIGHT));
    }

    @Test
    @DisplayName("原子计数失败后仍能接受同一消息的重投")
    void retriesAfterWriteFailure() {
        doThrow(new IllegalStateException()).doNothing().when(counters).collect(any(GroupSpeechMessage.class));

        assertThatThrownBy(() -> collector.onGroupMessage(message(GROUP))).isInstanceOf(IllegalStateException.class);
        collector.onGroupMessage(message(GROUP));

        verify(counters, times(2)).collect(any(GroupSpeechMessage.class));
    }

    private static Stream<TelegramMessage> ignoredMessages() {
        return Stream.of(
                message(new TelegramChat(-99, "supergroup")),
                message(new TelegramChat(GROUP.id(), "private")),
                message(new TelegramChat(GROUP.id(), "channel")),
                new TelegramMessage(1, GROUP, new TelegramUser(80, true, null), 1, BODY),
                new TelegramMessage(1, GROUP, new TelegramUser(0, false, null), 1, BODY),
                new TelegramMessage(1, GROUP, null, 1, BODY),
                new TelegramMessage(1, GROUP, USER, 1, null),
                new TelegramMessage(1, GROUP, USER, 1, "  "),
                new TelegramMessage(1, GROUP, USER, 1, " /ops"));
    }

    private static TelegramMessage message(TelegramChat chat) {
        return new TelegramMessage(12, chat, USER, MIDNIGHT.minusSeconds(1).getEpochSecond(), BODY);
    }
}
