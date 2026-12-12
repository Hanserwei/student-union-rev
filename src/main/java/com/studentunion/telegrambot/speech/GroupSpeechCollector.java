package com.studentunion.telegrambot.speech;

import java.time.Clock;
import java.util.LinkedHashSet;

import org.springframework.stereotype.Component;

import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.BotGroupMessageListener;
import com.studentunion.telegrambot.state.BotSpeechCounterStore;

/** 仅统计允许群内真人的普通文本。去重窗口只持有群号和消息编号，不保留更新或发送者资料。 */
@Component
class GroupSpeechCollector implements BotGroupMessageListener {
    private static final int RECENT_MESSAGE_LIMIT = 65_536;

    private final TelegramBotProperties properties;
    private final BotSpeechCounterStore counters;
    private final Clock clock;
    private final LinkedHashSet<MessageKey> recent = new LinkedHashSet<>();

    GroupSpeechCollector(TelegramBotProperties properties, BotSpeechCounterStore counters, Clock clock) {
        this.properties = properties;
        this.counters = counters;
        this.clock = clock;
    }

    /**
     * 服务消息与无正文媒体在当前投影中均没有文本，只接收可确认的普通发言。
     * @throws RuntimeException 计数失败时释放消息编号，允许传输层重投
     */
    @Override
    public void onGroupMessage(TelegramMessage message) {
        if (!properties.enabled() || !properties.speech().enabled() || !message.chat().group()
                || !properties.speech().groupIds().contains(message.chat().id())) {
            return;
        }
        TelegramUser sender = message.from();
        String text = message.text();
        if (sender == null || sender.isBot() || sender.id() <= 0 || text == null || text.isBlank()
                || text.stripLeading().startsWith("/")) {
            return;
        }

        var key = new MessageKey(message.chat().id(), message.messageId());
        if (!reserve(key)) {
            return;
        }
        try {
            // 计数端口从同一接收时刻派生 UTC 日期和最后发言时间，避免跨午夜两次取时。
            counters.increment(sender.id(), clock.instant());
        } catch (RuntimeException failure) {
            synchronized (recent) {
                recent.remove(key);
            }
            throw failure;
        }
    }

    /** 仅串行认领本实例最近收到的编号，数据库写入不占用群间共享的锁。 */
    private boolean reserve(MessageKey key) {
        synchronized (recent) {
            if (!recent.add(key)) {
                return false;
            }
            if (recent.size() > RECENT_MESSAGE_LIMIT) {
                recent.removeFirst();
            }
            return true;
        }
    }

    /**
     * Telegram 消息编号仅在所属群内唯一。
     * @param chatId 白名单内的群标识
     * @param messageId 群内消息编号，重投时保持不变
     */
    private record MessageKey(long chatId, long messageId) {}
}
