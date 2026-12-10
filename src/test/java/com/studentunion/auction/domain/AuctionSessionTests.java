package com.studentunion.auction.domain;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("竞拍价格、时间边界与延时预算")
class AuctionSessionTests {
    private static final Instant END = Instant.parse("2026-01-02T00:00:00Z");
    private static final Instant START = END.minusSeconds(3600);
    private final UUID bidder = UUID.randomUUID();
    private final AuctionSession session = auction(300);

    @Test
    @DisplayName("首价可恰等于 200，低于起拍价的出价被拒绝")
    void startingPrice() {
        assertThatThrownBy(() -> session.acceptBid(bidder, 199, START)).isInstanceOf(BusinessException.class);
        assertThat(session.acceptBid(bidder, 200, START)).isZero();
        assertThat(session.minNextBidAmount()).isEqualTo(300L);
    }

    @Test
    @DisplayName("领先者可连续出价，每次至少加 100")
    void incumbentMayRaise() {
        session.acceptBid(bidder, 200, START);

        assertThatThrownBy(() -> session.acceptBid(bidder, 299, START)).isInstanceOf(BusinessException.class);
        session.acceptBid(bidder, 300, START);
        assertThat(session.minNextBidAmount()).isEqualTo(400L);
    }

    @ParameterizedTest
    @CsvSource({"61000,0", "60001,0", "60000,30", "59999,30", "1,30"})
    @DisplayName("最后 60 秒的左边界按实际时刻判定")
    void extensionBoundary(long millisBeforeEnd, int expectedSeconds) {
        assertThat(session.acceptBid(bidder, 200, END.minusMillis(millisBeforeEnd))).isEqualTo(expectedSeconds);
        assertThat(session.effectiveEndsAt()).isEqualTo(END.plusSeconds(expectedSeconds));
    }

    @ParameterizedTest
    @CsvSource({"300,10,0", "305,10,5"})
    @DisplayName("延时逐步累积，最后一步只用剩余预算")
    void extensionBudget(int budget, int fullExtensions, int finalStep) {
        AuctionSession limited = auction(budget);
        long price = 200;
        for (int i = 0; i < fullExtensions; i++) {
            assertThat(limited.acceptBid(bidder, price, limited.effectiveEndsAt().minusSeconds(60))).isEqualTo(30);
            price += 100;
        }

        assertThat(limited.acceptBid(bidder, price, limited.effectiveEndsAt().minusSeconds(60))).isEqualTo(finalStep);
        assertThat(limited.acceptBid(bidder, price + 100, limited.effectiveEndsAt().minusSeconds(1))).isZero();
        assertThat(limited.totalExtendedSeconds()).isEqualTo(budget);
    }

    @ParameterizedTest
    @CsvSource({"0", "1"})
    @DisplayName("截止点及其后拒绝出价")
    void expired(long afterEnd) {
        assertThatThrownBy(() -> session.acceptBid(bidder, 200, END.plusSeconds(afterEnd)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("开始之前拒绝出价")
    void notStarted() {
        assertThatThrownBy(() -> session.acceptBid(bidder, 200, START.minusNanos(1)))
                .isInstanceOf(BusinessException.class);
    }

    private static AuctionSession auction(int budget) {
        return AuctionSession.publish(new AuctionConfiguration("资格", "说明", "规则", "须知", null,
                new AuctionRules(200, 100, 60, 30, budget, "SAPPER", "工兵"), START, END));
    }
}
