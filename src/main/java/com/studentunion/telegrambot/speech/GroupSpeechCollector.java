package com.studentunion.telegrambot.speech;

import java.time.Clock;

import org.springframework.stereotype.Component;

import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.BotGroupMessageListener;
import com.studentunion.telegrambot.state.BotSpeechCounterRepository;
import com.studentunion.telegrambot.state.GroupSpeechMessage;

/** 仅统计允许群内真人的普通文本。群内编号与计数一并提交，不缓存更新正文。 */
@Component
class GroupSpeechCollector implements BotGroupMessageListener {

    private final TelegramBotProperties properties;
    private final BotSpeechCounterRepository counters;
    private final Clock clock;

    GroupSpeechCollector(TelegramBotProperties properties, BotSpeechCounterRepository counters, Clock clock) {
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

        counters.collect(
                new GroupSpeechMessage(message.chat().id(), message.messageId(), sender.id(), clock.instant()));
    }
}
