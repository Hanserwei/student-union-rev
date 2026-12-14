package com.studentunion.telegrambot.notification.delivery;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.auction.AuctionActivatedEvent;
import com.studentunion.catalog.ListingPendingReviewEvent;
import com.studentunion.content.AnnouncementPublishedEvent;
import com.studentunion.report.ReportSubmittedEvent;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.DomainEvent;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.config.TelegramBotProperties;

/** 监听器在提交后独立事务登记投递，进程重启仍能恢复预约和已知失败的收件人。 */
@Repository
public class NotificationOutbox {
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock;
    private final String botKey;

    NotificationOutbox(JdbcClient jdbc, JsonMapper json, Clock clock, TelegramBotProperties properties) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
        this.botKey = properties.polling().botKey();
    }

    /** 与所有收件人共用监听器事务，任一保存失败都会释放事件键。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean begin(DomainEvent event) {
        return jdbc.sql("""
                INSERT INTO telegram_bot_notified_event (event_type, event_id) VALUES (?, ?) ON CONFLICT DO NOTHING
                """).params(event.getClass().getName(), event.eventId()).update() == 1;
    }

    /** 只有公告按原始计划延后，其余通知在提交后即可领取。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(DomainEvent event, long chatId, TelegramText card) {
        CityCode city = switch (event) {
            case ReportSubmittedEvent report -> report.cityCode();
            case ListingPendingReviewEvent listing -> listing.cityCode();
            default -> null;
        };
        AnnouncementPublishedEvent announcement = event instanceof AnnouncementPublishedEvent item ? item : null;
        UUID auctionId = event instanceof AuctionActivatedEvent activation ? activation.auctionId() : null;
        jdbc.sql("""
                INSERT INTO telegram_bot_delivery (id, bot_key, event_type, event_id, chat_id, review_city,
                    announcement_id, auction_id, card, due_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?) ON CONFLICT DO NOTHING
                """).params(UUID.randomUUID(), botKey, event.getClass().getName(), event.eventId(), chatId,
                city == null ? null : city.value(), announcement == null ? null : announcement.announcementId(),
                auctionId, json.writeValueAsString(card),
                Timestamp.from(announcement == null ? clock.instant() : announcement.publishedAt()))
                .update();
    }

    /** 单条语句认领并释放行锁，后续 HTTP 等待不持有连接。 */
    Optional<PendingDelivery> claim() {
        return jdbc.sql("""
                UPDATE telegram_bot_delivery
                SET status = 'SENDING', claim_id = gen_random_uuid(), attempts = attempts + 1, updated_at = now()
                WHERE id = (SELECT id FROM telegram_bot_delivery WHERE bot_key = ? AND status = 'READY'
                    AND due_at <= ? ORDER BY due_at, id LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING id, claim_id, event_type, event_id, chat_id, review_city, announcement_id,
                    auction_id, card, attempts
                """).params(botKey, Timestamp.from(clock.instant())).query((rs, _) -> {
            String city = rs.getString("review_city");
            return new PendingDelivery(rs.getObject("id", UUID.class), rs.getObject("claim_id", UUID.class),
                    rs.getString("event_type"), rs.getObject("event_id", UUID.class),
                    rs.getLong("chat_id"), city == null ? null : new CityCode(city),
                    rs.getObject("announcement_id", UUID.class), rs.getObject("auction_id", UUID.class),
                    json.readValue(rs.getString("card"), TelegramText.class),
                    rs.getInt("attempts"));
        }).optional();
    }

    /** 只允许仍在发送的本次认领改变状态，拒绝旧工作线程覆盖人工核对结论。 */
    void finish(PendingDelivery item, String status, Duration delay) {
        complete(item, status, delay, "SKIPPED".equals(status) ? item.attempts() - 1 : item.attempts());
    }

    /** 本地限流或资格查询故障未发出请求，只推迟到期时间并退还本次预占。 */
    void defer(PendingDelivery item, Duration delay) {
        complete(item, "READY", delay, item.attempts() - 1);
    }

    private void complete(PendingDelivery item, String status, Duration delay, int attempts) {
        jdbc.sql("""
                UPDATE telegram_bot_delivery SET status = ?, due_at = ?, attempts = ?, updated_at = now()
                WHERE id = ? AND claim_id = ? AND status = 'SENDING'
                """).params(status, Timestamp.from(clock.instant().plus(delay)), attempts, item.id(), item.claimId())
                .update();
    }
}
