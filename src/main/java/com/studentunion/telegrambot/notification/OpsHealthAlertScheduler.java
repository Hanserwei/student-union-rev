package com.studentunion.telegrambot.notification;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.telegrambot.security.BotSecurityContextRunner;
import com.studentunion.telegrambot.state.BotAlert;
import com.studentunion.telegrambot.state.BotAlertStateStore;

/** 定时巡检与业务通知独立启用。冷却和恢复由共享状态端口原子裁决，避免多实例各发一轮。 */
@Component
@ConditionalOnBooleanProperty(prefix = "app.telegram-bot", name = {"enabled", "health-alerts.enabled"})
class OpsHealthAlertScheduler {
    private static final Logger log = LoggerFactory.getLogger(OpsHealthAlertScheduler.class);
    private static final String ALERT_KEY = "ops-health";

    private final TelegramOperatorLookup operators;
    private final BotSecurityContextRunner security;
    private final OpsHealthReader reader;
    private final BotAlertStateStore alerts;
    private final BotNotificationSender sender;

    OpsHealthAlertScheduler(TelegramOperatorLookup operators, BotSecurityContextRunner security,
            OpsHealthReader reader, BotAlertStateStore alerts, BotNotificationSender sender) {
        this.operators = operators;
        this.security = security;
        this.reader = reader;
        this.alerts = alerts;
        this.sender = sender;
    }

    /** 凭证统计端口要求管理员身份，每轮复核有效绑定，无可用管理员时不领取通知资格。 */
    @Scheduled(fixedDelayString = "${app.telegram-bot.health-alerts.check-interval:1m}")
    void check() {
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
        }
    }

    /** 先读取未恢复指纹，只确认本轮开始时的故障，避免抹去其他实例刚发现的新异常。 */
    private void inspect() {
        Optional<BotAlert> previous = alerts.findActive(ALERT_KEY);
        OpsHealthSnapshot snapshot = reader.read();
        if (snapshot.healthy()) {
            if (previous.isPresent() && alerts.resolve(previous.orElseThrow())) {
                log.info("Telegram 运维巡检已全部恢复正常");
            }
            return;
        }

        if (alerts.claim(new BotAlert(ALERT_KEY, snapshot.fingerprint()))) {
            // 统计期间绑定或角色可能被撤销，发出前重新查询当前收件人。
            sender.sendHealthAlert(operators.activeAdminTelegramUserIds(), snapshot);
        }
    }
}
