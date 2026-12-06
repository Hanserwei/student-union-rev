package com.studentunion.incentive.domain.activity;

import java.util.UUID;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/** 运营配置的版本化写仓储。 */
public interface ActivityRepository extends CrudRepository<IncentiveActivity, UUID> {

    /** 返回当前作用域的最大展示序号，空集合返回 -1，供同事务追加。 */
    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM incentive_activity")
    int maxOrder();
}
