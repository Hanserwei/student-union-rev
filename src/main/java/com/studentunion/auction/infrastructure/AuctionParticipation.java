package com.studentunion.auction.infrastructure;

import java.math.BigInteger;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.auction.application.view.BidReceipt;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.ParticipantHold;
import com.studentunion.shared.error.ConflictException;

/** 保存场内出价与冻结状态。写方法由已持有场次行锁的事务调用。 */
@Repository
public class AuctionParticipation {
    private final JdbcClient jdbc;

    AuctionParticipation(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** 返回个人仍在场内的冻结额，无参与记录为零。 */
    public long frozen(UUID auctionId, UUID userId) {
        return jdbc.sql("SELECT frozen_points FROM auction_participant_hold WHERE auction_id=? AND user_id=?")
                .params(auctionId, userId).query(Long.class).optional().orElse(0L);
    }

    /** PostgreSQL 汇总 BIGINT 返回 NUMERIC，旧场次跨会员的冻结总额可能超出单个 Long。 */
    public BigInteger heldPointsTotal(UUID auctionId) {
        return jdbc.sql("""
                SELECT coalesce(sum(frozen_points),0) FROM auction_participant_hold
                WHERE auction_id=? AND settlement_state='HELD'
                """).param(auctionId).query((rs, i) -> rs.getBigDecimal(1).toBigIntegerExact()).single();
    }

    /** 追加不可改价的历史出价，并将个人冻结汇总更新到此次最高出价。 */
    public void recordBid(UUID auctionId, UUID userId, BidReceipt receipt) {
        jdbc.sql("""
                INSERT INTO auction_bid(id, auction_id, bidder_user_id, bid_amount, incremental_freeze_amount,
                    triggered_extension_seconds, placed_at) VALUES (?,?,?,?,?,?,?)
                """).params(receipt.bidId(), auctionId, userId, receipt.bidAmount(), receipt.incrementalFreezeAmount(),
                        receipt.triggeredExtensionSeconds(), Timestamp.from(receipt.placedAt())).update();
        jdbc.sql("""
                INSERT INTO auction_participant_hold(auction_id,user_id,highest_bid_amount,frozen_points,settlement_state)
                VALUES (?,?,?,?,'HELD') ON CONFLICT (auction_id,user_id) DO UPDATE SET
                    highest_bid_amount=excluded.highest_bid_amount, frozen_points=excluded.frozen_points,
                    version=auction_participant_hold.version+1
                """).params(auctionId, userId, receipt.bidAmount(), receipt.totalFrozenForSession()).update();
    }

    /**
     * 按数据库 UUID 升序取得全部待结算冻结，不同场次按同序锁住积分账户。
     * @throws ConflictException 旧持仓缺少同会员、同金额的出价凭据，无法安全交割
     */
    public List<ParticipantHold> held(UUID auctionId) {
        return jdbc.sql("""
                SELECT h.user_id, b.id AS bid_id, h.frozen_points FROM auction_participant_hold h
                LEFT JOIN auction_bid b ON b.auction_id=h.auction_id AND b.bid_amount=h.highest_bid_amount
                    AND b.bidder_user_id=h.user_id
                WHERE h.auction_id=? AND h.settlement_state='HELD' ORDER BY h.user_id
                """).param(auctionId).query((rs, i) -> {
                    // V9 没有持仓到原出价的外键。必须保留无匹配的行，否则场次关闭后仍可能遗留冻结。
                    UUID bidId = rs.getObject("bid_id", UUID.class);
                    if (bidId == null) {
                        throw new ConflictException("场内持仓缺少匹配的出价凭据，请先核对出价与资金记录");
                    }
                    return new ParticipantHold(rs.getObject("user_id", UUID.class), bidId, rs.getLong("frozen_points"));
                }).list();
    }

    /** 成功入账后释放场内冻结，保留曾经承诺的最高出价供历史页展示。 */
    public void closeHold(UUID auctionId, UUID userId, boolean winner, Instant now) {
        jdbc.sql("""
                UPDATE auction_participant_hold SET frozen_points=0, settlement_state=?, settled_at=?, version=version+1
                WHERE auction_id=? AND user_id=? AND settlement_state='HELD'
                """).params(winner ? "SETTLED_WINNER" : "REFUNDED", Timestamp.from(now), auctionId, userId).update();
    }

    /** 写入与场次唯一关联的中标资格。 */
    public void grant(UUID auctionId, UUID userId, AuctionRules rules, Instant now) {
        jdbc.sql("""
                INSERT INTO auction_qualification(id,auction_id,user_id,qualification_code,qualification_name,granted_at)
                VALUES (?,?,?,?,?,?)
                """).params(UUID.randomUUID(), auctionId, userId, rules.rewardQualificationCode(),
                        rules.rewardQualificationName(), Timestamp.from(now)).update();
    }

    /** 扫描已到期场次；结算事务取得锁后再次检查实际截止时间。 */
    public List<UUID> due(Instant now) {
        return jdbc.sql("""
                SELECT id FROM auction_session WHERE status='ACTIVE' AND effective_ends_at<=?
                ORDER BY effective_ends_at,id LIMIT 100
                """).param(Timestamp.from(now)).query(UUID.class).list();
    }
}
