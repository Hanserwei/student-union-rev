package com.studentunion.telegrambot.notification;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.studentunion.auction.AuctionActivatedEvent;
import com.studentunion.auction.AuctionSettledEvent;
import com.studentunion.content.AnnouncementPublishedEvent;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.config.TelegramBotProperties;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Telegram 公开频道播报与交割私聊")
class BroadcastNotifierTests extends NotifierFixture {
    private static final UUID AUCTION = UUID.randomUUID();
    private static final UUID WINNER = UUID.randomUUID();
    private static final AuctionSettledEvent SETTLED = new AuctionSettledEvent(
            UUID.randomUUID(), AUCTION, "春季场", WINNER, 630, NOW);

    @Test
    @DisplayName("关闭 Bot 时不播报或安排预约任务，也不查询交割收件人")
    void ignoresBroadcastsWhenDisabled() {
        DomainEventNotifier disabled = notifier(DISABLED, CHANNEL);

        disabled.onAnnouncementPublished(announcement(NOW.plusSeconds(30)));
        disabled.onAuctionActivated(activation());
        disabled.onAuctionSettled(SETTLED);

        verifyNoInteractions(operators, api, scheduler);
    }

    @Test
    @DisplayName("单独关闭操作员业务通知时保留配置的频道播报")
    void honorsOperatorNotificationSwitch() {
        TelegramBotProperties channelOnly = properties(Map.of("app.telegram-bot.enabled", "true"));

        notifier(channelOnly, CHANNEL).onAuctionSettled(SETTLED);

        assertThat(deliveredTo(CHANNEL).text()).contains("春季场");
        verifyNoInteractions(operators);
        verifyNoMoreInteractions(api);
    }

    @Test
    @DisplayName("全站公告只向配置频道发送无按钮纯文本")
    void broadcastsAnnouncement() {
        notifier.onAnnouncementPublished(announcement(NOW));

        TelegramText text = deliveredTo(CHANNEL);
        assertThat(text.text()).contains("全站", "开放时间");
        assertThat(text.replyMarkup()).isNull();
        verifyNoMoreInteractions(api);
        verifyNoInteractions(operators, scheduler);
    }

    @Test
    @DisplayName("预约公告延后到公开时刻，不能提前泄露标题")
    void defersAnnouncement() {
        Instant at = NOW.plusSeconds(60);
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);

        notifier.onAnnouncementPublished(announcement(at));

        verifyNoInteractions(api);
        verify(scheduler).schedule(task.capture(), eq(at));
        task.getValue().run();
        assertThat(deliveredTo(CHANNEL).text()).contains("开放时间");
    }

    @Test
    @DisplayName("上架仅向频道播报标题、起拍积分和预计截止时刻")
    void broadcastsActivation() {
        AuctionActivatedEvent event = activation();

        notifier.onAuctionActivated(event);

        TelegramText text = deliveredTo(CHANNEL);
        assertThat(text.text()).contains("春季场", "200", event.endsAt().toString()).doesNotContain(CONSOLE);
        assertThat(text.replyMarkup()).isNull();
        verifyNoMoreInteractions(api);
        verifyNoInteractions(operators);
    }

    @Test
    @DisplayName("交割分开发送频道结果和管理员摘要，双方均不展示中标人身份")
    void separatesPublicAndAdminSettlement() {
        when(operators.activeAdminTelegramUserIds()).thenReturn(List.of(ADMIN));

        notifier.onAuctionSettled(SETTLED);

        TelegramText broadcast = deliveredTo(CHANNEL);
        assertThat(broadcast.text()).contains("春季场", "630").doesNotContain(WINNER.toString(), AUCTION.toString());
        assertThat(broadcast.replyMarkup()).isNull();
        TelegramText summary = deliveredTo(ADMIN);
        assertThat(summary.text()).contains("交割完成", "630", NOW.toString()).doesNotContain(WINNER.toString());
        assertButton(summary, "/admin/auctions/" + AUCTION);
        verify(operators).activeAdminTelegramUserIds();
        verifyNoMoreInteractions(operators, api);
    }

    @Test
    @DisplayName("没有频道和管理台时，空场交割仍私聊管理员且省略链接")
    void handlesEmptyAuctionWithoutChannel() {
        TelegramBotProperties noConsole = properties(Map.of("app.telegram-bot.enabled", "true",
                "app.telegram-bot.notifications.enabled", "true"));
        when(operators.activeAdminTelegramUserIds()).thenReturn(List.of(ADMIN));

        notifier(noConsole, null).onAuctionSettled(
                new AuctionSettledEvent(UUID.randomUUID(), AUCTION, "春季场", null, 0, NOW));

        TelegramText summary = deliveredTo(ADMIN);
        assertThat(summary.text()).contains("无人出价").doesNotContain("null");
        assertThat(summary.replyMarkup()).isNull();
        verifyNoMoreInteractions(api);
    }

    @Test
    @DisplayName("频道发送失败不影响管理员收到交割摘要")
    void isolatesChannelFailure() {
        when(operators.activeAdminTelegramUserIds()).thenReturn(List.of(ADMIN));
        doThrow(new IllegalStateException()).when(api).sendMessage(eq(CHANNEL), any(TelegramText.class));

        notifier.onAuctionSettled(SETTLED);

        assertThat(deliveredTo(ADMIN).text()).contains("交割完成");
    }

    private static AnnouncementPublishedEvent announcement(Instant at) {
        return new AnnouncementPublishedEvent(UUID.randomUUID(), UUID.randomUUID(), null, "开放时间", at, NOW);
    }

    private static AuctionActivatedEvent activation() {
        return new AuctionActivatedEvent(UUID.randomUUID(), AUCTION, "春季场", 200, NOW.plusSeconds(60), NOW);
    }
}
