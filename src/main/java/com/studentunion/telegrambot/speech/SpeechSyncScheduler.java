package com.studentunion.telegrambot.speech;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.studentunion.incentive.api.SpeechIntake;
import com.studentunion.incentive.api.SpeechSyncResult;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.state.BotSpeechCounter;
import com.studentunion.telegrambot.state.BotSpeechCounterRepository;

/** 仅扫描有增量的发言记录，激励端按统计日、来源和累计数确认快照。 */
@Component
@ConditionalOnBooleanProperty(prefix = "app.telegram-bot", name = {"enabled", "speech.enabled"})
class SpeechSyncScheduler {
    private static final Logger log = LoggerFactory.getLogger(SpeechSyncScheduler.class);

    private final AtomicBoolean running = new AtomicBoolean();
    private final BotSpeechCounterRepository counters;
    private final SpeechIntake incentives;
    private final int batchSize;

    SpeechSyncScheduler(BotSpeechCounterRepository counters, SpeechIntake incentives,
            TelegramBotProperties properties) {
        this.counters = counters;
        this.incentives = incentives;
        this.batchSize = properties.speech().batchSize();
    }

    /** 每轮从头读取，以页尾快照推进游标，避免失败项反复占据首页而阻塞后续会员。 */
    @Scheduled(fixedRateString = "${app.telegram-bot.speech.sync-interval:1h}")
    void sync() {
        // 固定频率任务由独立虚拟线程执行，重叠轮次跳过，避免挤占全站固定延迟线程。
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            scan();
        } finally {
            running.set(false);
        }
    }

    private void scan() {
        BotSpeechCounter after = null;
        while (true) {
            List<BotSpeechCounter> page = counters.pending(after, batchSize);
            page.forEach(this::syncOne);
            if (page.size() < batchSize) {
                return;
            }
            after = page.getLast();
        }
    }

    /** 单条业务事务成功后只确认读到的计数，保留同步期间新增的发言供下轮采样。 */
    private void syncOne(BotSpeechCounter snapshot) {
        try {
            SpeechSyncResult result = incentives.syncSpeechSample(snapshot.telegramUserId(), snapshot.statDate(),
                    snapshot.messageCount(), snapshot.lastMessageAt());
            if (result == SpeechSyncResult.APPLIED || result == SpeechSyncResult.COVERED) {
                counters.markSynced(snapshot);
            }
        } catch (RuntimeException failure) {
            log.warn("Telegram 发言快照同步失败，保留至下轮重试，统计日 {}，异常类型 {}",
                    snapshot.statDate(), failure.getClass().getSimpleName());
        }
    }
}
