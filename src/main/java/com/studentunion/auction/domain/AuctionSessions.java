package com.studentunion.auction.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/** Spring Data JDBC 场次仓储，由继承的版本字段守卫聚合保存。 */
public interface AuctionSessions extends CrudRepository<AuctionSession, UUID> {
    /** 在调用方事务内锁住整场，出价与到期结算必须争用同一把锁。 */
    @Query("SELECT * FROM auction_session WHERE id=:id FOR UPDATE")
    Optional<AuctionSession> lockById(UUID id);
}
