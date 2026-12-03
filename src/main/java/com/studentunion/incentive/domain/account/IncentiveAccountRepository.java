package com.studentunion.incentive.domain.account;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/** 账户写仓储，已开户的会员先锁定聚合再计算分录余额。 */
public interface IncentiveAccountRepository extends CrudRepository<IncentiveAccount, UUID> {
    /** 锁定指定账户直至外层事务结束，串行化同一会员在多个场次或奖励中的资金变动。 */
    @Query("SELECT * FROM incentive_account WHERE user_id = :userId FOR UPDATE")
    Optional<IncentiveAccount> lock(UUID userId);
}
