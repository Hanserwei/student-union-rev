package com.studentunion.auction.persistence;

import java.math.BigInteger;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.auction.application.AuctionAudit;
import com.studentunion.auction.application.admin.AuctionCancellationReceipt;
import com.studentunion.auction.application.admin.AuctionChangeReceipt;
import com.studentunion.auction.application.admin.view.AdminAuctionBid;
import com.studentunion.auction.application.admin.view.AdminAuctionDetail;
import com.studentunion.auction.application.admin.view.AdminAuctionHold;
import com.studentunion.auction.application.admin.view.AuctionQualificationEntry;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.incentive.PointsStanding;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("管理员治理场次的版本、冻结款项与资格台账")
class AuctionAdminLifecyclePersistenceTests extends AuctionAdminFixture {

    @Test
    @DisplayName("待上架场次可改规则，上架后按新步长差额加价，有出价后禁止编辑")
    void lifecycle() {
        assertThat(reads.detail(auctionId).status()).isEqualTo(AuctionStatus.SCHEDULED);
        AuctionRules revised = new AuctionRules(300, 50, 60, 30, 300, "SAPPER", "工兵");
        AuctionChangeReceipt changed = service.revise(auctionId, configuration(revised), initialVersion, admin);
        service.activate(auctionId, changed.version(), admin);
        clock.set(START);
        UUID member = member();
        bidding.placeBid(auctionId, member, 300);
        bidding.placeBid(auctionId, member, 350);

        AdminAuctionDetail detail = reads.detail(auctionId);
        assertThat(detail.rules()).isEqualTo(revised);
        assertThat(detail.heldCount()).isOne();
        assertThat(detail.heldPointsTotal()).isEqualTo(BigInteger.valueOf(350));
        assertThatThrownBy(
                () -> service.revise(auctionId, configuration(AuctionRules.DEFAULTS), detail.version(), admin))
                .isInstanceOf(ConflictException.class);
        assertThat(reads.bids(auctionId, PAGE).items()).extracting(AdminAuctionBid::incrementalFreezeAmount)
                .containsExactly(50L, 300L);
    }

    @Test
    @DisplayName("多人举牌及差额加价后取消，全员解冻原路退回且审计与每人一笔退款对应")
    void cancelRefundsEveryone() {
        open();
        UUID first = member();
        UUID second = member();
        bidding.placeBid(auctionId, first, 200);
        bidding.placeBid(auctionId, second, 300);
        bidding.placeBid(auctionId, first, 400);
        long before = reads.detail(auctionId).version();

        AuctionCancellationReceipt cancelled = service.cancel(auctionId, before, "场次撤回", admin);

        assertThat(cancelled.refundedCount()).isEqualTo(2);
        assertThat(cancelled.refundedPointsTotal()).isEqualTo(700);
        assertThat(points.getStanding(first)).isEqualTo(new PointsStanding(first, 1000, 0, 1));
        assertThat(points.getStanding(second)).isEqualTo(new PointsStanding(second, 1000, 0, 1));
        assertThat(reads.holds(auctionId, PAGE).items()).hasSize(2).allSatisfy(hold -> {
            assertThat(hold.frozenPoints()).isZero();
            assertThat(hold.settlementState()).isEqualTo("REFUNDED");
            assertThat(hold.settledAt()).isEqualTo(START);
        });
        AdminAuctionDetail detail = reads.detail(auctionId);
        assertThat(detail.highestBidderUserId()).isEqualTo(first);
        assertThat(detail.highestBidAmount()).isEqualTo(400);
        assertThat(detail.bidCount()).isEqualTo(3);
        assertThat(detail.status()).isEqualTo(AuctionStatus.CANCELLED);
        assertThat(detail.settledAt()).isNull();
        assertThat(detail.winnerUserId()).isNull();
        assertThat(jdbc.sql("""
                SELECT available_delta FROM points_ledger WHERE entry_type='AUCTION_REFUND'
                  AND reference_id=? AND idempotency_key='auction-cancel-refund:' || reference_id::text || ':' || user_id::text
                ORDER BY available_delta
                """).param(auctionId).query(Long.class).list()).containsExactly(300L, 400L);
        assertThat(jdbc.sql("""
                SELECT count(*) FROM admin_audit_log WHERE target_id=? AND reason='场次撤回' AND action=?
                  AND detail_json @> '{"auctionStatus":"CANCELLED","refundedCount":2,"refundedPointsTotal":700}'::jsonb
                """)
                .params(auctionId.toString(), AuctionAudit.AUCTION_CANCELLED.code()).query(Integer.class).single())
                .isOne();
        assertThatThrownBy(() -> service.cancel(auctionId, cancelled.version(), "重复", admin))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("持仓缺少出价凭据时全场取消失败，不会遗漏冻结或留下成功审计")
    void requireBidEvidenceForEveryRefund() {
        open();
        UUID first = member();
        UUID second = member();
        bidding.placeBid(auctionId, first, 200);
        bidding.placeBid(auctionId, second, 300);
        // 数据库允许没有匹配出价的 HELD 持仓，取消事务应拒绝整场退款。
        jdbc.sql("DELETE FROM auction_bid WHERE auction_id=? AND bidder_user_id=?").params(auctionId, second).update();
        long version = reads.detail(auctionId).version();

        assertThatThrownBy(() -> service.cancel(auctionId, version, "核对历史出价", admin))
                .isInstanceOf(ConflictException.class).hasMessageContaining("出价凭据");

        assertThat(reads.detail(auctionId).status()).isEqualTo(AuctionStatus.ACTIVE);
        assertThat(reads.detail(auctionId).version()).isEqualTo(version);
        assertThat(reads.holds(auctionId, PAGE).items()).extracting(AdminAuctionHold::settlementState)
                .containsExactly("HELD", "HELD");
        assertThat(points.getStanding(first).frozenPoints()).isEqualTo(200);
        assertThat(points.getStanding(second).frozenPoints()).isEqualTo(300);
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=? AND action=?")
                .params(auctionId.toString(), AuctionAudit.AUCTION_CANCELLED.code()).query(Integer.class).single())
                .isZero();
    }

    @Test
    @DisplayName("后续会员退款失败，回滚先前会员全部资金、持仓与成功审计")
    void rollbackOnFundingFailure() {
        open();
        UUID first = member();
        UUID second = member();
        bidding.placeBid(auctionId, first, 200);
        bidding.placeBid(auctionId, second, 300);
        // 按数据库的 UUID 升序破坏最后处理的账户，确保前一个退款已在同一事务内执行。
        UUID last = reads.holds(auctionId, PAGE).items().getLast().userId();
        jdbc.sql("UPDATE incentive_account SET frozen_points=0 WHERE user_id=?").param(last).update();
        long version = reads.detail(auctionId).version();

        assertThatThrownBy(() -> service.cancel(auctionId, version, "对账", admin)).isInstanceOf(BusinessException.class);

        assertThat(reads.detail(auctionId).version()).isEqualTo(version);
        assertThat(reads.holds(auctionId, PAGE).items()).extracting(AdminAuctionHold::settlementState)
                .containsOnly("HELD");
        assertThat(jdbc.sql("SELECT count(*) FROM points_ledger WHERE reference_id=? AND entry_type='AUCTION_REFUND'")
                .param(auctionId).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=? AND action=?")
                .params(auctionId.toString(), AuctionAudit.AUCTION_CANCELLED.code()).query(Integer.class).single())
                .isZero();
    }

    @Test
    @DisplayName("手动结算到期场次，资格按场次、会员与编码检索并回填中标人")
    void settleNow() {
        open();
        UUID winner = member();
        bidding.placeBid(auctionId, winner, 200);
        long before = reads.detail(auctionId).version();
        clock.set(END);

        AuctionChangeReceipt settled = service.settleNow(auctionId, before, admin);

        AdminAuctionDetail detail = reads.detail(auctionId);
        assertThat(detail.version()).isEqualTo(settled.version()).isGreaterThan(before);
        assertThat(detail.status()).isEqualTo(AuctionStatus.SETTLED);
        assertThat(detail.winnerUserId()).isEqualTo(winner);
        assertThat(reads.qualifications(winner, auctionId, "SAPPER", null, PAGE).items())
                .extracting(AuctionQualificationEntry::id).containsExactly(detail.qualification().id());
        assertThat(points.getStanding(winner)).isEqualTo(new PointsStanding(winner, 800, 0, 1));
        assertThat(jdbc.sql("SELECT detail_json->>'winnerUserId' FROM admin_audit_log WHERE action=? AND target_id=?")
                .params(AuctionAudit.AUCTION_SETTLED.code(), auctionId.toString()).query(String.class).single())
                .isEqualTo(winner.toString());
        assertThatThrownBy(() -> service.settleNow(auctionId, detail.version(), admin))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("过期版本不能取消且实际截止点前不能手动结算")
    void actionGuards() {
        open();
        assertThatThrownBy(() -> service.cancel(auctionId, initialVersion, "旧页面", admin))
                .isInstanceOf(ConflictException.class);

        long version = reads.detail(auctionId).version();
        assertThatThrownBy(() -> service.settleNow(auctionId, version, admin)).isInstanceOf(ConflictException.class);
        assertThat(reads.detail(auctionId).status()).isEqualTo(AuctionStatus.ACTIVE);
    }
}
