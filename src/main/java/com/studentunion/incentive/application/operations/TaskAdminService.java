package com.studentunion.incentive.application.operations;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.operations.view.IncentiveConfigRevision;
import com.studentunion.incentive.domain.task.TaskDefinition;
import com.studentunion.incentive.domain.task.TaskDefinitionRepository;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.jdbc.ForeignKeyConflict;

/** 任务配置更新和领取通过同一任务行协调，已领取会员保留历史奖励。 */
@Service
@Transactional
public class TaskAdminService {
    private final TaskDefinitionRepository tasks;
    private final IncentiveConfigAudit audit;

    TaskAdminService(TaskDefinitionRepository tasks, IncentiveConfigAudit audit) {
        this.tasks = tasks;
        this.audit = audit;
    }

    /** 新建任务；数据库唯一索引裁决并发创建同一编码。 */
    public IncentiveConfigRevision create(TaskSettings settings) {
        TaskDefinition task = TaskDefinition.create(settings.code(), settings.title(), settings.description(),
                settings.rule(), !Boolean.FALSE.equals(settings.enabled()), settings.sortOrder());
        return save(task, "TASK_CREATED");
    }

    /** 后续领取按新目标与奖励计算，旧版本不能覆盖现有配置。 */
    public IncentiveConfigRevision revise(UUID id, long version, TaskSettings settings) {
        TaskDefinition task = current(id, version);
        task.revise(settings.code(), settings.title(), settings.description(), settings.rule(), settings.sortOrder());
        if (settings.enabled() != null) {
            task.changeStatus(settings.enabled());
        }
        return save(task, "TASK_UPDATED");
    }

    /** 按读取版本启停任务。 */
    public IncentiveConfigRevision status(UUID id, long version, boolean enabled) {
        TaskDefinition task = current(id, version);
        task.changeStatus(enabled);
        return save(task, enabled ? "TASK_ENABLED" : "TASK_DISABLED");
    }

    /**
     * 核对配置状态与版本后删除，审计快照随删除一并提交。
     * @throws ConflictException 删除条件不满足或配置已被修改
     * @throws ResourceNotFoundException 配置不存在
     */
    public void delete(UUID id, long version, String reason) {
        TaskDefinition task = current(id, version);
        task.requireDeletable();
        String conflict = "任务已有会员进度或领取记录，不能删除";
        if (tasks.hasMemberProgress(id)) {
            throw new ConflictException(conflict);
        }
        // 校验后新插入的进度由同一外键保护，数据库最终裁决并发删除。
        ForeignKeyConflict.run(() -> tasks.delete(task), conflict);
        audit.recordDeletion("TASK", id, reason, Map.of("title", task.title(), "version", version, "code", task.code()));
    }

    private TaskDefinition current(UUID id, long version) {
        TaskDefinition task = tasks.findById(id).orElseThrow(() -> new ResourceNotFoundException("任务不存在"));
        AggregateVersions.require(task, version);
        return task;
    }

    private IncentiveConfigRevision save(TaskDefinition task, String action) {
        long version = Objects.requireNonNull(tasks.save(task).version());
        return audit.record("TASK", action, task.id().toString(), version, Map.of("version", version));
    }
}
