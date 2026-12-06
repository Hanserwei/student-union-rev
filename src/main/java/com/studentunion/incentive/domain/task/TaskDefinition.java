package com.studentunion.incentive.domain.task;

import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 会员任务配置。修订规则保留任务 ID，既有领取事实始终关联同一任务。 */
@Table("incentive_task")
public final class TaskDefinition extends AuditedAggregate {
    @Id private final UUID id;
    private String code;
    private String title;
    private String description;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    private TaskRule rule;
    private boolean enabled;
    private int sortOrder;

    TaskDefinition(UUID id, String code, String title, String description, TaskRule rule, boolean enabled) {
        this.id = id;
        this.code = code;
        this.title = title;
        this.description = description;
        this.rule = rule;
        this.enabled = enabled;
    }

    /** 建立可独立启停的任务，奖励与领取条件在首次保存前核验。 */
    public static TaskDefinition create(String code, String title, String description, TaskRule rule, boolean enabled, int sortOrder) {
        validate(code, title, description, rule);
        var task = new TaskDefinition(UUID.randomUUID(), code, title, description, rule, enabled);
        task.reorder(sortOrder);
        return task;
    }

    /** 更新后续领取时使用的目标和奖励，历史已领取状态继续有效。 */
    public void revise(String code, String title, String description, TaskRule rule, @Nullable Integer sortOrder) {
        validate(code, title, description, rule);
        if (sortOrder != null) {
            reorder(sortOrder);
        }
        this.code = code;
        this.title = title;
        this.description = description;
        this.rule = rule;
    }

    private static void validate(String code, String title, String description, TaskRule rule) {
        if (code.isBlank() || title.isBlank() || description.isBlank() || rule.targetValue() <= 0
                || rule.rewardPoints() < 0 || rule.rewardReputation() < 0) {
            throw new BusinessException("任务须有编码和完整文案，目标须为正数，奖励不能为负");
        }
    }

    /** 停用后会员无法继续领取。 */
    public void changeStatus(boolean enabled) { this.enabled = enabled; }

    /** 后台审计和进度使用同一任务标识。 */
    public UUID id() { return id; }

    /**
     * 避免移除仍在会员任务列表中展示的配置。
     * @throws ConflictException 任务仍处于启用状态
     */
    public void requireDeletable() {
        if (enabled) {
            throw new ConflictException("启用中的任务请先停用再删除");
        }
    }

    /** 运营审计留存删除前的配置标题。 */
    public String title() { return title; }

    /** 提供运营人员为该任务指定的业务编码。 */
    public String code() { return code; }

    /**
     * 独立调整运营列表中的展示位置。
     * @throws BusinessException 序号为负
     */
    public void reorder(int sortOrder) {
        if (sortOrder < 0) {
            throw new BusinessException("展示序号不能为负");
        }
        this.sortOrder = sortOrder;
    }
}
