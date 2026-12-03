package com.studentunion.incentive.domain.task;

import java.time.Instant;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 一人一任务的进度聚合，乱序或重发的累计观测不能倒退进度，也不能恢复领取权。 */
@Table("user_task_progress")
public class TaskProgress extends AuditedAggregate {
    @Id private final TaskProgressId id;
    private int currentValue;
    private TaskStatus status;
    private @Nullable Instant claimedAt;

    TaskProgress(TaskProgressId id, int currentValue, TaskStatus status, @Nullable Instant claimedAt) {
        this.id = id;
        this.currentValue = currentValue;
        this.status = status;
        this.claimedAt = claimedAt;
    }

    /**
     * 合并服务端观测到的累计值，已领取的记录保留结算快照。
     * @throws BusinessException 观测值为负数
     */
    public void observe(int observed, int target) {
        if (observed < 0) {
            throw new BusinessException("任务进度不能为负数");
        }
        if (status != TaskStatus.CLAIMED) {
            currentValue = Math.max(currentValue, observed);
            status = currentValue >= target ? TaskStatus.CLAIMABLE : TaskStatus.IN_PROGRESS;
        }
    }

    /**
     * 在锁定的任务规则下核对当前目标，防止按过期目标领赏。
     * @throws BusinessException 当前进度不足
     * @throws ConflictException 奖励已领取
     */
    public void claim(int target, Instant now) {
        if (status == TaskStatus.CLAIMED) {
            throw new ConflictException("任务奖励已领取");
        }
        if (currentValue < target) {
            throw new BusinessException("任务尚未完成");
        }
        status = TaskStatus.CLAIMED;
        claimedAt = now;
    }
}
