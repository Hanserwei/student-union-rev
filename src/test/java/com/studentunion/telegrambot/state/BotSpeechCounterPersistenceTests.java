package com.studentunion.telegrambot.state;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.studentunion.telegrambot.speech.BotSpeechCounter;
import com.studentunion.telegrambot.speech.BotSpeechCounterRepository;
import com.studentunion.telegrambot.speech.GroupSpeechMessage;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("群发言计数与已同步快照")
class BotSpeechCounterPersistenceTests extends BotStatePersistenceFixture {
    @Autowired
    BotSpeechCounterRepository counters;

    @Test
    @DisplayName("并发消息按 UTC 归日，旧快照确认不会漏掉后续发言或倒退同步进度")
    void countsAndAcknowledgesSnapshots() throws Exception {
        counters.collect(new GroupSpeechMessage(-101, 1, 9, MIDNIGHT.minusSeconds(1)));
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> tasks = IntStream.range(0, 20)
                    .<Future<?>>mapToObj(i -> pool.submit(
                            () -> counters.collect(new GroupSpeechMessage(-101, i + 2, 9, MIDNIGHT.plusSeconds(i)))))
                    .toList();
            for (Future<?> task : tasks) {
                task.get();
            }
        }
        BotSpeechCounter yesterday = counters.pending(null, 1).getFirst();
        BotSpeechCounter snapshot = counters.pending(yesterday, 1).getFirst();
        assertThat(yesterday.statDate()).isEqualTo(LocalDate.parse("2026-04-30"));
        assertThat(snapshot).isEqualTo(new BotSpeechCounter(LocalDate.parse("2026-05-01"),
                9, 20, MIDNIGHT.plusSeconds(19)));

        counters.collect(new GroupSpeechMessage(-101, 22, 9, MIDNIGHT));
        counters.markSynced(yesterday);
        counters.markSynced(snapshot);

        BotSpeechCounter next = counters.pending(null, 1).getFirst();
        assertThat(next.messageCount()).isEqualTo(21);
        assertThat(jdbc.sql("""
                SELECT synced_count FROM telegram_bot_speech_counter WHERE stat_date = ? AND telegram_user_id = ?
                """).params(next.statDate(), next.telegramUserId()).query(Integer.class).single()).isEqualTo(20);
        counters.markSynced(next);
        counters.markSynced(snapshot);
        assertThat(counters.pending(null, 1)).isEmpty();
    }
}
