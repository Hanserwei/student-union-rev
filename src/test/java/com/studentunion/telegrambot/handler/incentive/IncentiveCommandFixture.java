package com.studentunion.telegrambot.handler.incentive;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import com.studentunion.telegrambot.handler.auction.AuctionDashboard;
import com.studentunion.telegrambot.handler.identity.MemberCommandFixture;

import static org.mockito.Mockito.mock;

/** 固定在北京时间已经跨日、UTC 尚未跨日的时刻，以捕获意外使用本地时区的逻辑。 */
abstract class IncentiveCommandFixture extends MemberCommandFixture {
    static final Instant NOW = Instant.parse("2026-05-02T19:30:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneId.of("Asia/Shanghai"));

    final IncentiveCommandHandler handler = new IncentiveCommandHandler(
            identity, incentives, chat, presenter, links,
            new RankingCommand(incentives, chat, presenter, CLOCK, mock(AuctionDashboard.class)));
}
