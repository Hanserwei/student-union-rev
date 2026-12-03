package com.studentunion.auction.persistence;

import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import com.studentunion.auction.application.admin.view.AdminAuctionHold;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.incentive.PointsStanding;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("跨场次交割与取消的并发资金一致性")
class AuctionClosingConcurrencyPersistenceTests extends AuctionAdminFixture {
    @Autowired TransactionTemplate transactions;

    @Test
    @DisplayName("两场次同时取消与结算，共用的两名参与者按同序解冻或核销")
    void concurrentSettlementAndCancellation() throws Exception {
        open();
        UUID other = service.create(configuration(AuctionRules.DEFAULTS), AuctionStatus.ACTIVE, null, admin).auctionId();
        UUID first = member();
        UUID second = member();
        bidding.placeBid(auctionId, first, 200);
        bidding.placeBid(auctionId, second, 300);
        bidding.placeBid(other, second, 200);
        bidding.placeBid(other, first, 300);
        long cancelVersion = reads.detail(auctionId).version();
        long settleVersion = reads.detail(other).version();
        clock.set(END);

        CyclicBarrier bothLocked = new CyclicBarrier(2);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> cancel = workers.submit(() -> afterLock(auctionId, bothLocked,
                    () -> service.cancel(auctionId, cancelVersion, "并发撤场", admin)));
            Future<?> settle = workers.submit(() -> afterLock(other, bothLocked,
                    () -> service.settleNow(other, settleVersion, admin)));
            cancel.get(15, TimeUnit.SECONDS);
            settle.get(15, TimeUnit.SECONDS);
        }

        assertThat(points.getStanding(first)).isEqualTo(new PointsStanding(first, 700, 0, 1));
        assertThat(points.getStanding(second)).isEqualTo(new PointsStanding(second, 1000, 0, 1));
        assertThat(reads.holds(auctionId, PAGE).items()).extracting(AdminAuctionHold::settlementState)
                .containsExactly("REFUNDED", "REFUNDED");
        assertThat(reads.holds(other, PAGE).items()).extracting(AdminAuctionHold::settlementState)
                .containsExactlyInAnyOrder("REFUNDED", "SETTLED_WINNER");
        assertThat(reads.detail(auctionId).status()).isEqualTo(AuctionStatus.CANCELLED);
        assertThat(reads.detail(other).winnerUserId()).isEqualTo(first);
    }

    /** 让双方分别持住自己的场次锁后同时争用共享的资金账户，避免线程调度将场景串行执行。 */
    private void afterLock(UUID id, CyclicBarrier bothLocked, Runnable action) {
        transactions.executeWithoutResult(status -> {
            jdbc.sql("SELECT id FROM auction_session WHERE id=? FOR UPDATE").param(id).query(UUID.class).single();
            try {
                bothLocked.await(5, TimeUnit.SECONDS);
            } catch (Exception failure) {
                throw new AssertionError("两场次未同时进入资金处理阶段", failure);
            }
            action.run();
        });
    }
}
