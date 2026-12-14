package com.studentunion.telegrambot.notification;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.telegrambot.client.TelegramApiException;
import com.studentunion.telegrambot.notification.alert.BotAlert;
import com.studentunion.telegrambot.notification.alert.BotAlertClaim;
import com.studentunion.telegrambot.notification.alert.BotAlertState;
import com.studentunion.telegrambot.notification.alert.BotAlertStateRepository;
import com.studentunion.telegrambot.security.BotSecurityContextRunner;

/** 定时巡检与业务通知独立启用。冷却和恢复由共享状态端口原子裁决，避免多实例各发一轮。 */
@Component
@ConditionalOnBooleanProperty(prefix = "app.telegram-bot", name = {"enabled", "health-alerts.enabled"})
class OpsHealthAlertScheduler {
    private static final Logger log = LoggerFactory.getLogger(OpsHealthAlertScheduler.class);
    private static final String ALERT_KEY = "ops-health";

    private static final Duration RETRY = Duration.ofSeconds(30);
    private final AtomicBoolean running = new AtomicBoolean();
    private final TelegramOperatorLookup operators;
    private final BotSecurityContextRunner security;
    private final OpsHealthReader reader;
    private final BotAlertStateRepository alerts;
    private final BotNotificationSender sender;

    OpsHealthAlertScheduler(TelegramOperatorLookup operators, BotSecurityContextRunner security,
            OpsHealthReader reader, BotAlertStateRepository alerts, BotNotificationSender sender) {
        this.operators = operators;
        this.security = security;
        this.reader = reader;
        this.alerts = alerts;
        this.sender = sender;
    }

    /** 凭证统计端口要求管理员身份，每轮复核有效绑定，无可用管理员时不领取通知资格。 */
    // 虚拟线程调度器会串行运行所有 fixedDelay 任务。独立触发并限制一轮在途巡检。
    @Scheduled(fixedRateString = "${app.telegram-bot.health-alerts.check-interval:1m}")
    void check() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            for (long id : operators.activeAdminTelegramUserIds()) {
                TelegramOperator admin = operators.findActiveOperator(id).orElse(null);
                if (admin != null && admin.telegramUserId() == id && admin.actor().hasRole(ActorRole.ADMIN)) {
                    security.run(admin, this::inspect);
                    return;
                }
            }
        } catch (RuntimeException failure) {
            log.warn("Telegram 运维巡检未完成，异常类型 {}", failure.getClass().getSimpleName());
        } finally {
            running.set(false);
        }
    }

    /** 采样前固定代次，未能领取时丢弃本次样本。下一轮重新读取状态和所有指标。 */
    private void inspect() {
        Optional<BotAlertState> previous = alerts.snapshot(ALERT_KEY);
        OpsHealthSnapshot snapshot = reader.read();
        if (snapshot.healthy()) {
            if (previous.filter(state -> !state.resolved()).filter(alerts::resolve).isPresent()) {
                log.info("Telegram 运维巡检已全部恢复正常");
            }
            return;
        }

        alerts.claim(new BotAlert(ALERT_KEY, snapshot.fingerprint()), previous)
                .ifPresent(claim -> notify(claim, snapshot));
    }

    /** 短租约只协调发送权，空名单和失败均保留可补投资格。每位管理员成功后立即独立记账。 */
    private void notify(BotAlertClaim claim, OpsHealthSnapshot snapshot) {
        List<Long> current = operators.activeAdminTelegramUserIds();
        Duration delay = current.isEmpty() ? RETRY : Duration.ZERO;
        for (long recipient : current) {
            if (claim.delivered().contains(recipient)) {
                continue;
            }
            if (!alerts.renew(claim)) {
                return;
            }
            try {
                sender.sendHealthAlert(recipient, snapshot);
            } catch (RuntimeException failure) {
                delay = RETRY;
                log.warn("Telegram 健康告警待补投，异常类型 {}", failure.getClass().getSimpleName());
                if (failure instanceof TelegramApiException error && error.statusCode() == 429) {
                    delay = error.retryAfter().compareTo(RETRY) > 0 ? error.retryAfter() : RETRY;
                    break;
                }
                continue;
            }
            alerts.delivered(claim, recipient);
        }
        alerts.complete(claim, delay);
    }
}
