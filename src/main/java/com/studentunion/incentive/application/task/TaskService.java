package com.studentunion.incentive.application.task;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.reward.IncentiveRewards;
import com.studentunion.incentive.application.task.view.TaskView;
import com.studentunion.incentive.domain.task.TaskProgress;
import com.studentunion.incentive.domain.task.TaskProgressId;
import com.studentunion.incentive.domain.task.TaskRule;
import com.studentunion.incentive.infrastructure.task.TaskStore;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 协调可信的累计进度与一次性奖励领取。客户端只能提交任务标识。 */
@Service
public class TaskService {
    private final TaskStore tasks;
    private final IncentiveRewards rewards;
    private final Clock clock;

    TaskService(TaskStore tasks, IncentiveRewards rewards, Clock clock) {
        this.tasks = tasks;
        this.rewards = rewards;
        this.clock = clock;
    }

    /** 含未开始、可领取和已领取的启用任务，仅展示本人的进度。 */
    @Transactional(readOnly = true)
    public List<TaskView> list(UUID owner) {
        return tasks.list(owner);
    }

    /**
     * 接收服务端可信来源的累计观测值。迟到的较小值不会回退进度。
     * @throws BusinessException 观测值为负
     * @throws ResourceNotFoundException 任务不存在或已停用
     */
    @Transactional
    public void recordProgress(UUID owner, UUID taskId, int observed) {
        TaskRule rule = tasks.lockRule(taskId);
        TaskProgress progress = tasks.lockProgress(new TaskProgressId(owner, taskId));
        progress.observe(observed, rule.targetValue());
        tasks.save(progress);
    }

    /**
     * 锁定本人进度后，同事务完成状态转换与双账本入账，失败时一并回滚。
     * @throws ResourceNotFoundException 任务不存在或已停用
     * @throws BusinessException 当前进度未达标
     * @throws ConflictException 本人已领取过该奖励
     */
    @Transactional
    public TaskView claim(UUID owner, UUID taskId) {
        var id = new TaskProgressId(owner, taskId);
        TaskRule rule = tasks.lockRule(taskId);
        TaskProgress progress = tasks.lockProgress(id);
        progress.claim(rule.targetValue(), clock.instant());
        tasks.save(progress);
        rewards.grantTask(owner, taskId, rule.rewardPoints(), rule.rewardReputation());
        return tasks.view(id);
    }
}
