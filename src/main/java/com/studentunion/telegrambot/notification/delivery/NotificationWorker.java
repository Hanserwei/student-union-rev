package com.studentunion.telegrambot.notification.delivery;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.studentunion.auction.AuctionActivatedEvent;
import com.studentunion.auction.api.AuctionBroadcastLookup;
import com.studentunion.content.AnnouncementPublishedEvent;
import com.studentunion.content.api.AnnouncementBroadcastLookup;
import com.studentunion.content.api.AnnouncementPublication;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.shared.security.ReviewCityDirectory;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramApiException;
import com.studentunion.telegrambot.config.TelegramBotProperties;

/** 每实例只允许一轮有界发送任务。使用独立虚拟线程，不阻塞全站固定延迟调度线程。 */
@Component
@ConditionalOnBooleanProperty(prefix = "app.telegram-bot", name = "enabled")
class NotificationWorker {
    private static final Logger log = LoggerFactory.getLogger(NotificationWorker.class);
    private final AtomicBoolean active = new AtomicBoolean();
    private final NotificationOutbox outbox;
    private final TelegramApiClient api;
    private final AnnouncementBroadcastLookup announcements;
    private final AuctionBroadcastLookup auctions;
    private final TelegramOperatorLookup operators;
    private final ReviewCityDirectory cities;
    private final TelegramBotProperties settings;

    NotificationWorker(NotificationOutbox outbox, TelegramApiClient api, AnnouncementBroadcastLookup announcements,
            AuctionBroadcastLookup auctions, TelegramOperatorLookup operators, ReviewCityDirectory cities,
            TelegramBotProperties settings) {
        this.outbox = outbox;
        this.api = api;
        this.announcements = announcements;
        this.auctions = auctions;
        this.operators = operators;
        this.cities = cities;
        this.settings = settings;
    }

    /** 限制每轮认领数，优先处理最早到期任务。收到 429 后让出本轮。 */
    @Scheduled(fixedRateString = "1s")
    void drain() {
        if (!active.compareAndSet(false, true)) {
            return;
        }
        try {
            for (int n = 0; n < 50 && !api.coolingDown(); n++) {
                PendingDelivery item = outbox.claim().orElse(null);
                if (item == null || !send(item)) {
                    break;
                }
            }
        } finally {
            active.set(false);
        }
    }

    /** 资格查询失败尚未触发外部请求，可以安全重试。发送结果不确定时保留待核对记录。 */
    private boolean send(PendingDelivery item) {
        boolean allowed;
        try {
            allowed = eligible(item);
        } catch (RuntimeException unavailable) {
            outbox.defer(item, Duration.ofSeconds(5));
            return true;
        }
        if (!allowed) {
            outbox.finish(item, "SKIPPED", Duration.ZERO);
            return true;
        }
        try {
            api.sendMessage(item.chatId(), item.card());
        } catch (TelegramApiException failure) {
            if (failure.localCooldown()) {
                outbox.defer(item, failure.retryAfter());
                return false;
            }
            if (failure.statusCode() == 429 || failure.statusCode() >= 500) {
                retry(item, failure.retryAfter());
            } else {
                uncertain(item);
            }
            return failure.statusCode() != 429;
        } catch (RuntimeException unknown) {
            uncertain(item);
            return true;
        }
        outbox.finish(item, "SENT", Duration.ZERO);
        return true;
    }

    private boolean eligible(PendingDelivery item) {
        if (item.chatId() < 0) {
            if (!Objects.equals(settings.notifications().broadcastChannelId(), item.chatId())) {
                return false;
            }
            // 升级前的上架卡片没有场次标识，不能仅凭频道匹配放行。
            if (AuctionActivatedEvent.class.getName().equals(item.eventType())) {
                return item.auctionId() != null && auctions.isActive(item.auctionId());
            }
            if (AnnouncementPublishedEvent.class.getName().equals(item.eventType())) {
                return item.announcementId() != null && announcements.isVisible(
                        new AnnouncementPublication(item.announcementId(), item.eventId()));
            }
            return true;
        }
        if (!settings.notifications().enabled()) {
            return false;
        }
        if (item.city() == null) {
            return operators.activeAdminTelegramUserIds().contains(item.chatId());
        }
        return cities.enabledCities().contains(item.city())
                && operators.activeReviewerTelegramUserIds(item.city()).contains(item.chatId());
    }

    private void retry(PendingDelivery item, Duration requested) {
        if (item.attempts() >= 8) {
            uncertain(item);
            return;
        }
        Duration delay = Duration.ofSeconds(1L << item.attempts());
        outbox.finish(item, "READY", requested.compareTo(delay) > 0 ? requested : delay);
    }

    private void uncertain(PendingDelivery item) {
        log.warn("Telegram 通知发送失败，任务 {} 需要核对", item.id());
        outbox.finish(item, "REVIEW", Duration.ZERO);
    }
}
