package com.studentunion.auction.domain;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("场次配置冻结、上架与取消的状态边界")
class AuctionSessionAdminTests {
    private static final Instant START = Instant.parse("2026-01-01T10:00:00Z");
    private static final Instant END = START.plusSeconds(600);
    private final AuctionSession session = AuctionSession
            .schedule(new AuctionConfiguration("资格", "说明", "规则", "须知", null, AuctionRules.DEFAULTS, START, END));

    @Test
    @DisplayName("待上架场次即使已到开始时间也不接受出价")
    void scheduled() {
        assertThat(session.status()).isEqualTo(AuctionStatus.SCHEDULED);
        assertThatThrownBy(() -> session.requireOpen(START)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("待上架场次可重新安排已过去的窗口，实际截止点随之更新")
    void reschedule() {
        revise(END);

        assertThat(session.effectiveEndsAt()).isEqualTo(END.plusSeconds(60));
        assertThat(session.scheduledEndsAt()).isEqualTo(session.effectiveEndsAt());
    }

    @Test
    @DisplayName("已上架且尚未开拍时可以修订")
    void editBeforeStart() {
        session.activate(START.minusSeconds(1));
        revise(START.minusNanos(1));

        assertThat(session.rules().startingPrice()).isEqualTo(300);
    }

    @Test
    @DisplayName("开拍瞬间零出价也拒绝变更价格")
    void editAtStart() {
        session.activate(START);

        assertThatThrownBy(() -> revise(START)).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("产生承诺后即使时钟回退至开拍前也拒绝改价")
    void editAfterBid() {
        session.activate(START);
        session.acceptBid(UUID.randomUUID(), 200, START);

        assertThatThrownBy(() -> revise(START.minusSeconds(1))).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("原定截止瞬间已不能上架")
    void expiredActivation() {
        assertThatThrownBy(() -> session.activate(END)).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("取消保留原领先者与价格承诺")
    void cancelActive() {
        UUID bidder = UUID.randomUUID();
        session.activate(START);
        session.acceptBid(bidder, 300, START);

        session.cancel();

        assertThat(session.status()).isEqualTo(AuctionStatus.CANCELLED);
        assertThat(session.highestBidderUserId()).isEqualTo(bidder);
        assertThat(session.minNextBidAmount()).isEqualTo(400);
        assertThat(session.settleIfDue(END)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = AuctionStatus.class, names = {"SETTLED", "CANCELLED"})
    @DisplayName("终态禁止编辑、激活和取消")
    void terminal(AuctionStatus terminal) {
        if (terminal == AuctionStatus.CANCELLED) {
            session.cancel();
        } else {
            session.activate(START);
            session.settleIfDue(END);
        }

        assertThatThrownBy(() -> revise(START.minusSeconds(1))).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> session.activate(START)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(session::cancel).isInstanceOf(ConflictException.class);
    }

    private void revise(Instant at) {
        AuctionRules rules = new AuctionRules(300, 10, 30, 10, 60, "SAPPER", "工兵");
        session.reviseBeforeBids(
                new AuctionConfiguration("新资格", "说明", "规则", "须知", null, rules, START, END.plusSeconds(60)), at);
    }
}
