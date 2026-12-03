package com.studentunion.auction.persistence;

import java.math.BigInteger;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.auction.application.admin.AuctionCancellationReceipt;
import com.studentunion.auction.application.admin.view.AdminAuctionDetail;
import com.studentunion.incentive.PointsStanding;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("竞拍整场退款的金额上限与存量对账")
class AuctionRefundCapacityPersistenceTests extends AuctionAdminFixture {

    @Test
    @DisplayName("同一会员差额抬价可抵达整场 Long 上限，一分不差地全额退款")
    void refundCapacityBoundary() {
        open();
        UUID bidder = member(Long.MAX_VALUE);
        bidding.placeBid(auctionId, bidder, Long.MAX_VALUE - 100);

        bidding.placeBid(auctionId, bidder, Long.MAX_VALUE);
        AdminAuctionDetail detail = reads.detail(auctionId);
        AuctionCancellationReceipt receipt = service.cancel(auctionId, detail.version(), "金额上限核算", admin);

        assertThat(detail.heldPointsTotal()).isEqualTo(BigInteger.valueOf(Long.MAX_VALUE));
        assertThat(receipt.refundedPointsTotal()).isEqualTo(Long.MAX_VALUE);
        assertThat(points.getStanding(bidder)).isEqualTo(new PointsStanding(bidder, Long.MAX_VALUE, 0, 1));
    }

    @Test
    @DisplayName("新增会员的担保会使整场退款超过 Long 时，拒绝出价并保留原资金与场次")
    void rejectUnrefundableBid() {
        open();
        UUID leader = member(Long.MAX_VALUE);
        UUID challenger = member(Long.MAX_VALUE);
        long first = Long.MAX_VALUE / 2;
        bidding.placeBid(auctionId, leader, first);
        long version = reads.detail(auctionId).version();

        assertThatThrownBy(() -> bidding.placeBid(auctionId, challenger, first + 100)).isInstanceOf(ConflictException.class);

        assertThat(points.getStanding(challenger)).isEqualTo(new PointsStanding(challenger, Long.MAX_VALUE, 0, 1));
        assertThat(reads.detail(auctionId).version()).isEqualTo(version);
        assertThat(reads.bids(auctionId, PAGE).totalElements()).isOne();
    }

    @Test
    @DisplayName("历史单场合计超出 Long 时详情展示精确数值，取消明确冲突且无部分退款")
    void oversizedLegacyHolds() {
        open();
        UUID leader = member(Long.MAX_VALUE);
        long first = Long.MAX_VALUE / 2;
        bidding.placeBid(auctionId, leader, first);
        UUID challenger = member(Long.MAX_VALUE);
        // V9 的单笔约束允许下列历史出价及冻结，它们合计超过新退款审计字段可表示的上限。
        long historical = first + 100;
        UUID bidId = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO auction_bid(id,auction_id,bidder_user_id,bid_amount,incremental_freeze_amount,
                        triggered_extension_seconds,placed_at) VALUES (?,?,?,?,?,0,now())
                """).params(bidId, auctionId, challenger, historical, historical).update();
        jdbc.sql("""
                INSERT INTO auction_participant_hold(auction_id,user_id,highest_bid_amount,frozen_points,settlement_state)
                VALUES (?,?,?,?,'HELD')
                """).params(auctionId, challenger, historical, historical).update();
        points.freezeForAuction(challenger, auctionId, bidId, historical, "auction-freeze:" + bidId);
        jdbc.sql("UPDATE auction_session SET highest_bid_amount=?,highest_bidder_user_id=?,bid_count=2,version=version+1 WHERE id=?")
                .params(historical, challenger, auctionId).update();

        AdminAuctionDetail detail = reads.detail(auctionId);
        assertThat(detail.heldPointsTotal()).isEqualTo(BigInteger.valueOf(first).add(BigInteger.valueOf(historical)));
        assertThatThrownBy(() -> service.cancel(auctionId, detail.version(), "存量检查", admin))
                .isInstanceOf(ConflictException.class);
        assertThat(reads.detail(auctionId).version()).isEqualTo(detail.version());
        assertThat(points.getStanding(leader).frozenPoints()).isEqualTo(first);
        assertThat(points.getStanding(challenger).frozenPoints()).isEqualTo(historical);
    }
}
