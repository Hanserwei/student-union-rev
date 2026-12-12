package com.studentunion.telegrambot.speech;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.state.BotSpeechCounter;
import com.studentunion.telegrambot.state.BotSpeechCounterStore;

/** 仅扫描有增量的发言记录，激励端以统计日和采样时刻幂等接收全日累计值。 */
@Component
@ConditionalOnBooleanProperty(prefix = "app.telegram-bot", name = {"enabled", "speech.enabled"})
class SpeechSyncScheduler {
    private static final Logger log = LoggerFactory.getLogger(SpeechSyncScheduler.class);

    private final BotSpeechCounterStore counters;
    private final IncentiveOpsPort incentives;
    private final int batchSize;

    SpeechSyncScheduler(BotSpeechCounterStore counters, IncentiveOpsPort incentives, TelegramBotProperties properties) {
        this.counters = counters;
        this.incentives = incentives;
        this.batchSize = properties.speech().batchSize();
    }

    /** 每轮从头读取，以页尾快照推进游标，避免失败项反复占据首页而阻塞后续会员。 */
    @Scheduled(fixedDelayString = "${app.telegram-bot.speech.sync-interval:1h}")
    void sync() {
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
            incentives.syncSpeechSample(snapshot.telegramUserId(), snapshot.statDate(),
                    snapshot.messageCount(), snapshot.lastMessageAt());
            counters.markSynced(snapshot);
        } catch (RuntimeException failure) {
            log.warn("Telegram 发言快照同步失败，保留至下轮重试，统计日 {}，异常类型 {}",
                    snapshot.statDate(), failure.getClass().getSimpleName());
        }
    }
}
