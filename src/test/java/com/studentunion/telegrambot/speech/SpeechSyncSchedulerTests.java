package com.studentunion.telegrambot.speech;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.studentunion.incentive.api.SpeechIntake;
import com.studentunion.incentive.api.SpeechSyncResult;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.state.BotSpeechCounter;
import com.studentunion.telegrambot.state.BotSpeechCounterRepository;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("发言累计快照同步")
class SpeechSyncSchedulerTests {
    private static final Instant LAST = Instant.parse("2026-05-01T23:59:59Z");
    private static final LocalDate DATE = LocalDate.ofInstant(LAST, ZoneOffset.UTC);
    private static final BotSpeechCounter FIRST = new BotSpeechCounter(DATE, 41, 13, LAST, 10);
    private static final BotSpeechCounter SECOND = new BotSpeechCounter(DATE, 42, 20, LAST, 0);

    private final TelegramBotProperties settings = properties(
            Map.of("app.telegram-bot.enabled", "true", "app.telegram-bot.bot-token", "test",
                    "app.telegram-bot.speech.enabled", "true", "app.telegram-bot.speech.batch-size", "2"));
    private final BotSpeechCounterRepository counters = mock();
    private final SpeechIntake incentives = mock();
    private final SpeechSyncScheduler scheduler = new SpeechSyncScheduler(counters, incentives, settings);

    @BeforeEach
    void accept() {
        when(incentives.syncSpeechSample(anyLong(), any(), anyInt(), any())).thenReturn(SpeechSyncResult.APPLIED);
    }

    @ParameterizedTest
    @CsvSource({"false,false,0", "false,true,0", "true,false,0", "true,true,1"})
    @DisplayName("同步器只在 Bot 和采集均开启时装配")
    void requiresBothSwitches(boolean bot, boolean speech, int expected) {
        new ApplicationContextRunner().withUserConfiguration(SpeechSyncScheduler.class)
                .withPropertyValues("app.telegram-bot.enabled=" + bot, "app.telegram-bot.speech.enabled=" + speech)
                .withBean(TelegramBotProperties.class, () -> settings)
                .withBean(BotSpeechCounterRepository.class, () -> counters)
                .withBean(SpeechIntake.class, () -> incentives)
                .run(context -> assertThat(context.getBeansOfType(SpeechSyncScheduler.class)).hasSize(expected));
    }

    @Test
    @DisplayName("已同步十条的快照仍传全日十三条及最后发言时刻，成功才确认原快照")
    void sendsTotalBeforeAcknowledgingSnapshot() {
        when(counters.pending(null, 2)).thenReturn(List.of(FIRST));

        scheduler.sync();

        InOrder order = inOrder(incentives, counters);
        order.verify(incentives).syncSpeechSample(41, DATE, 13, LAST);
        order.verify(counters).markSynced(FIRST);
    }

    @Test
    @DisplayName("页尾同步失败也按末项续读下一日，下轮再从头重试失败项")
    void advancesPastFailedPageEnd() {
        Instant midnight = LAST.plusSeconds(1);
        var next = new BotSpeechCounter(DATE.plusDays(1), 41, 1, midnight, 0);
        when(counters.pending(null, 2)).thenReturn(List.of(FIRST, SECOND)).thenReturn(List.of(SECOND));
        when(counters.pending(SECOND, 2)).thenReturn(List.of(next));
        doThrow(new IllegalStateException()).doReturn(SpeechSyncResult.APPLIED).when(incentives).syncSpeechSample(42,
                DATE, 20, LAST);

        scheduler.sync();

        verify(counters).markSynced(FIRST);
        verify(counters, never()).markSynced(SECOND);
        verify(incentives).syncSpeechSample(41, next.statDate(), 1, midnight);
        verify(counters).markSynced(next);

        scheduler.sync();
        verify(counters).markSynced(SECOND);
    }

    @Test
    @DisplayName("某会员确认进度写入失败不影响同页后续会员")
    void continuesAfterAcknowledgementFailure() {
        when(counters.pending(null, 2)).thenReturn(List.of(FIRST, SECOND));
        doThrow(new IllegalStateException()).when(counters).markSynced(FIRST);

        scheduler.sync();

        verify(incentives).syncSpeechSample(42, DATE, 20, LAST);
        verify(counters).markSynced(SECOND);
    }
}
