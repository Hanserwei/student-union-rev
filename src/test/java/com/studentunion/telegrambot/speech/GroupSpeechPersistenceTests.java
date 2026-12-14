package com.studentunion.telegrambot.speech;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.support.NoOpTaskScheduler;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.incentive.api.SpeechIntake;
import com.studentunion.incentive.api.SpeechSyncResult;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.handler.TelegramUpdateDispatcher;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@ActiveProfiles("test")
@SpringBootTest(properties = {"app.telegram-bot.enabled=true", "app.telegram-bot.bot-token=test",
        "app.telegram-bot.speech.enabled=true",
        "app.telegram-bot.speech.group-ids=-101"})
// 由测试在明确的采集时刻发起同步，避免后台线程干扰在途新增消息的断言。
@Import(NoOpTaskScheduler.class)
@Transactional
@DisplayName("Telegram 群更新分发与 PostgreSQL 统计进度")
class GroupSpeechPersistenceTests {
    private static final Instant NOW = Instant.parse("2026-05-02T00:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 5, 2);
    private static final TelegramUser USER = new TelegramUser(789, false, null);

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    JdbcClient jdbc;
    @Autowired
    TelegramUpdateDispatcher dispatcher;
    @Autowired
    SpeechSyncScheduler scheduler;
    @Autowired
    BotSpeechCounterRepository counters;
    @MockitoBean
    Clock clock;
    @MockitoBean
    SpeechIntake incentives;

    @Test
    @DisplayName("群监听器自动接入，跨日重投只计一次，确认时保留同步期间新增的发言")
    void keepsNewMessagesDuringSync() {
        when(clock.instant()).thenReturn(NOW);
        dispatcher.dispatch(update(1));
        dispatcher.dispatch(update(1));
        doAnswer(_ -> {
            when(clock.instant()).thenReturn(NOW.plusSeconds(1));
            dispatcher.dispatch(update(2));
            return SpeechSyncResult.APPLIED;
        }).when(incentives).syncSpeechSample(USER.id(), DAY, 1, NOW);

        scheduler.sync();

        assertThat(counters.pending(null, 10))
                .containsExactly(new BotSpeechCounter(DAY, USER.id(), 2, NOW.plusSeconds(1)));
        assertThat(jdbc.sql("""
                SELECT synced_count FROM telegram_bot_speech_counter WHERE stat_date = ? AND telegram_user_id = ?
                """).params(DAY, USER.id()).query(Integer.class).single()).isOne();
    }

    private static TelegramUpdate update(long id) {
        var chat = new TelegramChat(-101, "supergroup");
        var message = new TelegramMessage(id, chat, USER, NOW.minusSeconds(10).getEpochSecond(), "普通发言");
        return new TelegramUpdate(id, message, null);
    }
}
