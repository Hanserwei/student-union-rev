package com.studentunion.incentive.domain.task;

import java.util.UUID;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/** 运营配置的版本化写仓储。 */
public interface TaskDefinitionRepository extends CrudRepository<TaskDefinition, UUID> {
    /** 历史进度和领取事实均须保留，即使进度仍为零也保护其关联配置。 */
    @Query("SELECT EXISTS (SELECT 1 FROM user_task_progress WHERE task_id = :id)")
    boolean hasMemberProgress(UUID id);
}
