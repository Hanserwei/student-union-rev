package com.studentunion.auction.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.auction.AuctionSettledEvent;
import com.studentunion.auction.domain.AuctionConfiguration;
import com.studentunion.auction.domain.AuctionSession;
import com.studentunion.auction.domain.AuctionSessions;
import com.studentunion.auction.domain.ParticipantHold;
import com.studentunion.auction.infrastructure.AuctionParticipation;
import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.shared.error.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("竞拍交割事件")
class AuctionSettlementEventTests {
    private static final Instant START = Instant.parse("2026-04-05T09:00:00Z");
    private static final Instant END = START.plusSeconds(600);

    private final AuctionSession session = AuctionSession.publish(
            new AuctionConfiguration("体验资格", "说明", "规则", "须知", null, null, START, END));
    private final AuctionSessions sessions = mock();
    private final AuctionParticipation participants = mock();
    private final PointsAccountPort points = mock();
    private final List<Object> events = new ArrayList<>();
    private final AuctionSettlementService service = new AuctionSettlementService(sessions, participants, points,
            Clock.fixed(END, ZoneOffset.UTC));

    @BeforeEach
    void lockSession() {
        when(sessions.save(session)).thenAnswer(_ -> {
            events.addAll(session.domainEvents());
            session.clearEvents();
            return session;
        });
        when(sessions.lockById(session.id())).thenReturn(Optional.of(session));
    }

    @Test
    @DisplayName("多人出价且中标者多次加价，成交额取中标者整笔持仓")
    void recordsWinningHold() {
        UUID winner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        session.acceptBid(winner, 200, START);
        session.acceptBid(other, 300, START.plusSeconds(1));
        session.acceptBid(winner, 400, START.plusSeconds(2));
        when(participants.held(session.id())).thenReturn(List.of(
                new ParticipantHold(winner, UUID.randomUUID(), 400),
                new ParticipantHold(other, UUID.randomUUID(), 300)));

        service.settle(session.id());

        assertThat(events).singleElement().isInstanceOfSatisfying(AuctionSettledEvent.class, event -> {
            assertThat(event.eventId()).isNotNull();
            assertThat(event.auctionId()).isEqualTo(session.id());
            assertThat(event.title()).isEqualTo(session.title());
            assertThat(event.winnerUserId()).isEqualTo(winner);
            assertThat(event.winningAmount()).isEqualTo(400);
            assertThat(event.occurredAt()).isEqualTo(END);
        });
    }

    @Test
    @DisplayName("空场交割时中标人为空、金额为零，定时任务重试不重复发布")
    void settlesEmptyAuctionOnce() {
        service.settle(session.id());
        service.settle(session.id());

        assertThat(events).singleElement().isInstanceOfSatisfying(AuctionSettledEvent.class, event -> {
            assertThat(event.winnerUserId()).isNull();
            assertThat(event.winningAmount()).isZero();
        });
    }

    @Test
    @DisplayName("出价触发延时时，原定截止时刻不发布结算事件")
    void waitsForExtension() {
        session.acceptBid(UUID.randomUUID(), 200, END.minusSeconds(1));

        service.settle(session.id());

        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("已取消场次即使到期也不发布结算事件")
    void ignoresCancellation() {
        session.cancel();

        service.settle(session.id());

        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("核销冻结积分失败时不发布结算事件")
    void skipsFailedSettlement() {
        UUID winner = UUID.randomUUID();
        UUID bidId = UUID.randomUUID();
        session.acceptBid(winner, 200, START);
        when(participants.held(session.id())).thenReturn(List.of(new ParticipantHold(winner, bidId, 200)));
        doThrow(new BusinessException("冻结积分不足")).when(points)
                .settleAuctionWin(eq(winner), eq(session.id()), eq(bidId), eq(200L), anyString());

        assertThatThrownBy(() -> service.settle(session.id())).isInstanceOf(BusinessException.class);

        assertThat(events).isEmpty();
    }
}
