package com.studentunion.auction.persistence;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.support.TransactionTemplate;

import com.studentunion.auction.AuctionActivatedEvent;
import com.studentunion.auction.AuctionSettledEvent;
import com.studentunion.auction.api.AuctionChangeSnapshot;
import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.auction.application.AuctionAudit;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.shared.domain.DomainEvent;

import static org.assertj.core.api.Assertions.assertThat;

@Import(AuctionEventProbe.class)
@DisplayName("竞拍状态变更与事件投递的事务边界")
class AuctionEventPersistenceTests extends AuctionAdminFixture {
    @Autowired
    AuctionOpsPort operations;
    @Autowired
    AuctionEventProbe probe;
    @Autowired
    TransactionTemplate transactions;

    @BeforeEach
    void clearPreviousEvents() {
        probe.reset();
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("管理员上架和到期手结分别提交后，监听器收到不同标识的场次事件")
    void commitsLifecycle() {
        operations.activate(auctionId, initialVersion, admin);
        clock.set(START);
        UUID winner = member();
        bidding.placeBid(auctionId, winner, 350);
        long version = operations.auctionDetail(auctionId).version();
        clock.set(END);

        operations.settleNow(auctionId, version, admin);

        assertThat(probe.committed()).extracting(DomainEvent::eventId).doesNotContainNull().doesNotHaveDuplicates();
        assertThat(probe.committed()).satisfiesExactly(
                first -> assertThat(first).isInstanceOfSatisfying(AuctionActivatedEvent.class,
                        event -> assertThat(event.auctionId()).isEqualTo(auctionId)),
                second -> assertThat(second).isInstanceOfSatisfying(AuctionSettledEvent.class, event -> {
                    assertThat(event.auctionId()).isEqualTo(auctionId);
                    assertThat(event.winnerUserId()).isEqualTo(winner);
                    assertThat(event.winningAmount()).isEqualTo(350);
                }));
    }

    @Test
    @DisplayName("运营上架和手动交割各自记录确认时提交的理由")
    void recordsManualReasons() {
        AuctionChangeSnapshot active = operations.activate(auctionId, initialVersion, "资格复核完成", admin);
        clock.set(END);

        operations.settleNow(auctionId, active.version(), "已核对截止时间", admin);

        assertThat(jdbc.sql("""
                SELECT reason FROM admin_audit_log
                WHERE target_id = ? AND action IN (?, ?) ORDER BY action
                """).params(auctionId.toString(), AuctionAudit.AUCTION_ACTIVATED.code(),
                AuctionAudit.AUCTION_SETTLED.code()).query(String.class).list())
                .containsExactly("资格复核完成", "已核对截止时间");
    }

    @Test
    @DisplayName("外层事务回滚时上架和交割均撤销，监听器收不到两次变更")
    void rollsBackBothTransitions() {
        transactions.executeWithoutResult(status -> {
            AuctionChangeSnapshot active = operations.activate(auctionId, initialVersion, admin);
            clock.set(END);
            operations.settleNow(auctionId, active.version(), admin);
            assertThat(probe.committed()).isEmpty();
            status.setRollbackOnly();
        });

        assertThat(reads.detail(auctionId).status()).isEqualTo(AuctionStatus.SCHEDULED);
        assertThat(probe.committed()).isEmpty();
    }
}
