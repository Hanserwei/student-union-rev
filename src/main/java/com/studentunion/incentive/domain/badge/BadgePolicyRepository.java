package com.studentunion.incentive.domain.badge;

import java.util.List;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/** 运营配置的版本化写仓储。 */
public interface BadgePolicyRepository extends CrudRepository<BadgePolicy, String> {
    /** 固定按级别取得排他锁，防止并发分别修改相邻门槛产生写偏斜。 */
    @Query("SELECT * FROM badge_definition ORDER BY tier_level FOR UPDATE")
    List<BadgePolicy> lockLadder();
}
