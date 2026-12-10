package com.studentunion.auction.persistence;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import com.studentunion.auction.application.AuctionAudit;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("受控删除场次的状态、资金历史与审计边界")
class AuctionDeletionPersistenceTests extends AuctionAdminFixture {
    @Autowired
    TransactionTemplate transactions;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("零参与的待上架或已取消场次可删除并留下版本和标题快照")
    void deletesEmptySession(boolean cancelled) {
        long version = cancelled ? service.cancel(auctionId, initialVersion, "取消空场", admin).version() : initialVersion;

        service.delete(auctionId, version, "重复建场", admin);

        assertThatThrownBy(() -> reads.detail(auctionId)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(jdbc.sql("""
                SELECT detail_json->>'title' FROM admin_audit_log
                WHERE target_id=? AND action=? AND reason='重复建场'
                  AND (detail_json->>'version')::bigint=? AND detail_json->>'auctionStatus'=?
                """)
                .params(auctionId.toString(), AuctionAudit.AUCTION_DELETED.code(), version,
                        cancelled ? "CANCELLED" : "SCHEDULED")
                .query(String.class).single()).isEqualTo("工兵资格");
    }

    @Test
    @DisplayName("外层事务回滚时场次与删除审计同步还原")
    void rollback() {
        transactions.executeWithoutResult(tx -> {
            service.delete(auctionId, initialVersion, "重复建场", admin);
            tx.setRollbackOnly();
        });

        assertThat(reads.detail(auctionId).version()).isEqualTo(initialVersion);
        assertThat(deletionCount()).isZero();
    }

    @Test
    @DisplayName("取消后旧版本的删除请求返回冲突并保留场次")
    void staleVersion() {
        long version = service.cancel(auctionId, initialVersion, "取消空场", admin).version();

        assertThatThrownBy(() -> service.delete(auctionId, initialVersion, "重复建场", admin))
                .isInstanceOf(ConflictException.class);

        assertThat(reads.detail(auctionId).version()).isEqualTo(version);
        assertThat(deletionCount()).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("已上架与已交割的空场受生命周期保护")
    void activeOrSettled(boolean settle) {
        open();
        if (settle) {
            clock.set(END);
            service.settleNow(auctionId, reads.detail(auctionId).version(), admin);
        }
        assertProtected("仅可删除");
    }

    @Test
    @DisplayName("已取消且退完保证金的场次仍保留所有历史")
    void refundedAuction() {
        open();
        bidding.placeBid(auctionId, member(), 200);
        service.cancel(auctionId, reads.detail(auctionId).version(), "取消并退款", admin);

        assertProtected("出价");
    }

    @Test
    @DisplayName("即使汇总计数为零也不能删除带独立出价明细的场次")
    void bidDespiteZeroCount() {
        jdbc.sql("""
                INSERT INTO auction_bid(id,auction_id,bidder_user_id,bid_amount,incremental_freeze_amount,
                        triggered_extension_seconds,placed_at) VALUES (?,?,?,200,200,0,now())
                """).params(UUID.randomUUID(), auctionId, member()).update();

        assertProtected("持仓或中标资格");
    }

    @Test
    @DisplayName("没有有效冻结或出价的历史退款持仓依然阻止删除")
    void holdDespiteZeroCount() {
        jdbc.sql("""
                INSERT INTO auction_participant_hold(auction_id,user_id,highest_bid_amount,frozen_points,settlement_state,settled_at)
                VALUES (?,?,200,0,'REFUNDED',now())
                """).params(auctionId, member()).update();

        assertProtected("持仓或中标资格");
    }

    private void assertProtected(String message) {
        long version = reads.detail(auctionId).version();

        assertThatThrownBy(() -> service.delete(auctionId, version, "核对", admin))
                .isInstanceOf(ConflictException.class).hasMessageContaining(message);

        assertThat(reads.detail(auctionId).version()).isEqualTo(version);
        assertThat(deletionCount()).isZero();
    }

    private int deletionCount() {
        return jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=? AND action=?")
                .params(auctionId.toString(), AuctionAudit.AUCTION_DELETED.code()).query(Integer.class).single();
    }
}
