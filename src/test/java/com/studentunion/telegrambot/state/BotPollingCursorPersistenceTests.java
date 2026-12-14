package com.studentunion.telegrambot.state;

import java.time.temporal.ChronoUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@DisplayName("长轮询断点与更新号代次")
class BotPollingCursorPersistenceTests extends BotStatePersistenceFixture {
    @Autowired
    BotPollingCursorRepository cursors;

    @Test
    @DisplayName("不同机器人游标隔离，旧确认不能覆盖新断点")
    void advancesMonotonically() throws Exception {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> newer = pool.submit(() -> cursors.advance("one", 42));
            Future<?> older = pool.submit(() -> cursors.advance("one", 41));
            newer.get();
            older.get();
        }
        cursors.advance("one", 3);

        assertThat(cursors.nextOffset("one")).isEqualTo(43);
        assertThat(cursors.nextOffset("two")).isZero();
    }

    @Test
    @DisplayName("长期空闲后从未确认队首恢复，允许新一代较小的更新编号")
    void restartsCursorEpoch() {
        cursors.advance("idle", 900);
        when(clock.instant()).thenReturn(MIDNIGHT.plus(7, ChronoUnit.DAYS));
        assertThat(cursors.nextOffset("idle")).isZero();

        cursors.advance("idle", 4);
        cursors.advance("idle", 3);

        assertThat(cursors.nextOffset("idle")).isEqualTo(5);
    }
}
