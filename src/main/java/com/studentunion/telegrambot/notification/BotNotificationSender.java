package com.studentunion.telegrambot.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;

/** 私聊只给正数用户标识，管理台路径仅放在按钮中，公开频道一律接收无键盘的纯文本。 */
@Component
class BotNotificationSender {
    private static final Logger log = LoggerFactory.getLogger(BotNotificationSender.class);

    private final TelegramApiClient api;
    private final ConsoleLinkBuilder links;
    private final Clock clock;
    private final TaskScheduler scheduler;
    private final @Nullable Long channelId;

    BotNotificationSender(TelegramApiClient api, ConsoleLinkBuilder links, Clock clock, TaskScheduler scheduler,
            TelegramBotProperties properties) {
        this.api = api;
        this.links = links;
        this.clock = clock;
        this.scheduler = scheduler;
        this.channelId = properties.notifications().broadcastChannelId();
    }

    /** 审核和交割提醒仅提供当前对象的管理台入口。 */
    void sendPrivate(List<Long> recipients, String text, String... path) {
        sendCard(recipients, text, button("打开管理台", path).stream().toList());
    }

    /** 事件与媒体分属不同的管理台页面，未配置基址时仍保留命令提示。 */
    void sendHealthAlert(List<Long> recipients, OpsHealthSnapshot snapshot) {
        List<InlineKeyboardButton> buttons = Stream.of(
                button("事件", "admin", "ops", "events"), button("媒体", "admin", "ops", "media"),
                button("发言日榜", "admin", "incentives", "rankings"), button("竞拍", "admin", "auctions"))
                .flatMap(Optional::stream).toList();
        sendCard(recipients, snapshot.message(), buttons);
    }

    void broadcast(String text) {
        if (channelId != null) {
            send(channelId, new TelegramText(text, null, null));
        }
    }

    /** 预约公告在发布事务中就会产生事件，必须等到公开时间才能将标题交给频道。 */
    void broadcastAt(Instant publishedAt, String text) {
        if (channelId == null) {
            return;
        }
        if (publishedAt.isAfter(clock.instant())) {
            scheduler.schedule(() -> broadcast(text), publishedAt);
        } else {
            broadcast(text);
        }
    }

    private Optional<InlineKeyboardButton> button(String label, String... path) {
        return links.link(path).map(url -> new InlineKeyboardButton(label, null, url));
    }

    private void sendCard(List<Long> recipients, String text, List<InlineKeyboardButton> buttons) {
        InlineKeyboardMarkup keyboard = buttons.isEmpty() ? null : new InlineKeyboardMarkup(List.of(buttons));
        var card = new TelegramText(text, null, keyboard);
        for (long recipient : recipients) {
            if (recipient > 0) {
                send(recipient, card);
            }
        }
    }

    /** 外部请求异常可能携带令牌、目标和原文，不能输出异常消息、堆栈或整个请求。 */
    private void send(long chatId, TelegramText message) {
        try {
            api.sendMessage(chatId, message);
        } catch (RuntimeException failure) {
            log.warn("Telegram 通知发送失败，异常类型 {}", failure.getClass().getSimpleName());
        }
    }
}
