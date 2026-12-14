package com.studentunion.telegrambot.notification;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.studentunion.auction.AuctionActivatedEvent;
import com.studentunion.auction.AuctionSettledEvent;
import com.studentunion.catalog.ListingIdentitySummary;
import com.studentunion.catalog.ListingPendingReviewEvent;
import com.studentunion.catalog.ListingReferenceLookup;
import com.studentunion.content.AnnouncementPublishedEvent;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.report.ReportSubmittedEvent;
import com.studentunion.shared.domain.DomainEvent;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.notification.delivery.NotificationOutbox;

/**
 * 始终注册提交后监听器，Bot 关闭时正常完成投递。外部请求不占用业务事务的数据库连接。
 * 操作员业务私聊遵循独立通知开关，公开播报仅在指定频道后投递。
 */
@Component
class DomainEventNotifier {
    private static final Logger log = LoggerFactory.getLogger(DomainEventNotifier.class);
    private final TelegramBotProperties properties;
    private final TelegramOperatorLookup operators;
    private final ListingReferenceLookup listings;
    private final BotNotificationSender sender;
    private final NotificationOutbox outbox;

    DomainEventNotifier(TelegramBotProperties properties, TelegramOperatorLookup operators,
            ListingReferenceLookup listings, BotNotificationSender sender, NotificationOutbox outbox) {
        this.properties = properties;
        this.operators = operators;
        this.listings = listings;
        this.sender = sender;
        this.outbox = outbox;
    }

    /** 只在查到本城收件人后补齐花名，报告正文、作者、凭证及其地址均不进入卡片。 */
    @ApplicationModuleListener(id = "telegrambot.report-submitted")
    public void onReportSubmitted(ReportSubmittedEvent event) {
        if (!properties.notifications().enabled()) {
            return;
        }
        notifyOnce(event, () -> {
            List<Long> recipients = operators.activeReviewerTelegramUserIds(event.cityCode());
            if (recipients.isEmpty()) {
                return;
            }
            String text = "报告待审核\n城市 %s · 编号 %s · 花名 %s\n凭证 %d 份".formatted(
                    event.cityCode().value(), label(event.displayCode()), stageName(event), event.evidenceCount());
            sender.sendPrivate(event, recipients, text, "review", "reports", event.reportId().toString());
        });
    }

    /** 同城审核收件人查询已合并全部活跃管理员，避免双角色账号收到重复通知。 */
    @ApplicationModuleListener(id = "telegrambot.listing-pending-review")
    public void onListingPendingReview(ListingPendingReviewEvent event) {
        if (!properties.notifications().enabled()) {
            return;
        }
        notifyOnce(event, () -> {
            String text = "档案待核验\n城市 %s · 编号 %s · 花名 %s".formatted(
                    event.cityCode().value(), label(event.displayCode()), label(event.stageName()));
            sender.sendPrivate(event, operators.activeReviewerTelegramUserIds(event.cityCode()), text,
                    "review", "listings", event.listingId().toString());
        });
    }

    /** 公告只向频道展示生效范围及标题，全站稿件没有城市代码。 */
    @ApplicationModuleListener(id = "telegrambot.announcement-published")
    public void onAnnouncementPublished(AnnouncementPublishedEvent event) {
        notifyOnce(event, () -> {
            String scope = event.cityCode() == null ? "全站" : event.cityCode().value();
            sender.broadcast(event, scope + "公告\n" + label(event.title()));
        });
    }

    /** 上架可以早于开拍，频道只展示起拍积分和上架时的预计截止时间。 */
    @ApplicationModuleListener(id = "telegrambot.auction-activated")
    public void onAuctionActivated(AuctionActivatedEvent event) {
        notifyOnce(event, () -> sender.broadcast(event, "竞拍已上架 · %s\n起拍 %d 积分，上架时预计截止 %s".formatted(
                label(event.title()), event.startingPrice(), event.endsAt())));
    }

    /** 交割结果不含中标人身份，管理台入口与交割时间仅发给活跃管理员。 */
    @ApplicationModuleListener(id = "telegrambot.auction-settled")
    public void onAuctionSettled(AuctionSettledEvent event) {
        notifyOnce(event, () -> {
            String result = event.winningAmount() == 0 ? "无人出价" : "成交 " + event.winningAmount() + " 积分";
            String summary = label(event.title()) + "\n" + result;
            sender.broadcast(event, "竞拍已结束 · " + summary);
            if (properties.notifications().enabled()) {
                sender.sendPrivate(event, operators.activeAdminTelegramUserIds(),
                        "竞拍交割完成 · " + summary + "\n交割时间 " + event.occurredAt(),
                        "admin", "auctions", event.auctionId().toString());
            }
        });
    }

    /** 仅使用与投稿城市和档案标识均匹配的最小引用，历史引用失效时保留投稿编号。 */
    private String stageName(ReportSubmittedEvent event) {
        try {
            ListingIdentitySummary listing = listings.findIdentities(List.of(event.listingId())).get(event.listingId());
            if (listing != null && event.listingId().equals(listing.listingId())
                    && event.cityCode().equals(listing.cityCode())) {
                return label(listing.stageName());
            }
        } catch (RuntimeException failure) {
            log.warn("Telegram 待审提醒无法补齐花名，异常类型 {}", failure.getClass().getSimpleName());
        }
        return "待核对";
    }

    /** 只登记投递任务。认领和所有收件人的持久化在独立事务内完成，失败交给 Modulith 重投。 */
    private void notifyOnce(DomainEvent event, Runnable action) {
        if (properties.enabled() && outbox.begin(event)) {
            action.run();
        }
    }

    /** 标题与花名均为自由文本，限制为单行，避免把联系方式、链接和凭据带入通知。 */
    private static String label(String value) {
        return OperatorText.summary(value, 120);
    }
}
