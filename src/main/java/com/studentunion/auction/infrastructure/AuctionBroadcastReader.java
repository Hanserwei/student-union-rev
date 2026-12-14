package com.studentunion.auction.infrastructure;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.auction.api.AuctionBroadcastLookup;

/** 上架通知可能晚于延时出价或交割到达，按场次当前有效截止时间判断。 */
@Repository
class AuctionBroadcastReader implements AuctionBroadcastLookup {
    private final JdbcClient jdbc;
    private final Clock clock;

    AuctionBroadcastReader(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public boolean isActive(UUID auctionId) {
        return jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM auction_session
                    WHERE id = ? AND status = 'ACTIVE' AND effective_ends_at > ?
                )
                """).params(auctionId, Timestamp.from(clock.instant())).query(Boolean.class).single();
    }
}
