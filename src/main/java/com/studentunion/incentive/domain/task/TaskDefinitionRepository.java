package com.studentunion.incentive.domain.task;

import java.util.UUID;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/** 运营配置的版本化写仓储。 */
public interface TaskDefinitionRepository extends CrudRepository<TaskDefinition, UUID> {
    /** 历史进度和领取事实均须保留，即使进度仍为零也保护其关联配置。 */
    @Query("SELECT EXISTS (SELECT 1 FROM user_task_progress WHERE task_id = :id)")
    boolean hasMemberProgress(UUID id);

    /** 返回当前作用域的最大展示序号，空集合返回 -1，供同事务追加。 */
    @Query("SELECT COALESCE(MAX(sort_order), -1) FROM incentive_task")
    int maxOrder();
}
