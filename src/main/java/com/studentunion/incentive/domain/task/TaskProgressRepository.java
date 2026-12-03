package com.studentunion.incentive.domain.task;

import java.util.Optional;

import org.springframework.data.repository.Repository;

/** 保存带版本与审计数据的任务进度聚合。 */
public interface TaskProgressRepository extends Repository<TaskProgress, TaskProgressId> {
    /** 按会员和任务的组合标识读取进度。 */
    Optional<TaskProgress> findById(TaskProgressId id);

    /** 保存由进度同步或领取产生的新版本。 */
    TaskProgress save(TaskProgress progress);
}
