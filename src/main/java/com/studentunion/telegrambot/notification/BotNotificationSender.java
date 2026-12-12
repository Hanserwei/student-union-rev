package com.studentunion.telegrambot.notification;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.shared.domain.DomainEvent;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.notification.delivery.NotificationOutbox;

/** 业务卡片先入持久队列。健康告警由带租约的巡检器独立发送，异常交给巡检器安排补投。 */
@Component
class BotNotificationSender {

    private final TelegramApiClient api;
    private final ConsoleLinkBuilder links;
    private final NotificationOutbox outbox;
    private final @Nullable Long channelId;

    BotNotificationSender(TelegramApiClient api, ConsoleLinkBuilder links, NotificationOutbox outbox,
            TelegramBotProperties properties) {
        this.api = api;
        this.links = links;
        this.outbox = outbox;
        this.channelId = properties.notifications().broadcastChannelId();
    }

    /** 只登记已授权的正数目标，异步发送前再次核对。 */
    void sendPrivate(DomainEvent event, List<Long> recipients, String text, String... path) {
        TelegramText card = card(text, button("打开管理台", path).stream().toList());
        for (long target : recipients) {
            if (target > 0) {
                outbox.enqueue(event, target, card);
            }
        }
    }

    /** 事件与媒体分属不同的管理台页面，未配置基址时仍保留命令提示。 */
    void sendHealthAlert(long recipient, OpsHealthSnapshot snapshot) {
        List<InlineKeyboardButton> buttons = Stream.of(
                button("事件", "admin", "ops", "events"), button("媒体", "admin", "ops", "media"),
                button("发言日榜", "admin", "incentives", "rankings"), button("竞拍", "admin", "auctions"))
                .flatMap(Optional::stream).toList();
        TelegramText message = card(snapshot.message(), buttons);
        api.sendMessage(recipient, message);
    }

    /** 频道任务没有管理台按钮。生效时间和公告批次由持久队列保留。 */
    void broadcast(DomainEvent event, String text) {
        if (channelId != null) {
            outbox.enqueue(event, channelId, new TelegramText(text, null, null));
        }
    }

    private Optional<InlineKeyboardButton> button(String label, String... path) {
        return links.link(path).map(url -> new InlineKeyboardButton(label, null, url));
    }

    private static TelegramText card(String text, List<InlineKeyboardButton> buttons) {
        InlineKeyboardMarkup keyboard = buttons.isEmpty() ? null : new InlineKeyboardMarkup(List.of(buttons));
        return new TelegramText(text, null, keyboard);
    }
}
