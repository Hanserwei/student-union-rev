package com.studentunion.incentive.infrastructure.task;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.AuditorAware;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.incentive.application.task.view.TaskView;
import com.studentunion.incentive.domain.task.TaskProgress;
import com.studentunion.incentive.domain.task.TaskProgressId;
import com.studentunion.incentive.domain.task.TaskProgressRepository;
import com.studentunion.incentive.domain.task.TaskRule;
import com.studentunion.incentive.domain.task.TaskStatus;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 启用任务及其个人进度的数据库视图与领取锁。 */
@Repository
public class TaskStore {
    private static final String TASKS = """
            SELECT t.id, t.code, t.title, t.description, t.target_value, t.reward_points, t.reward_reputation,
                   coalesce(p.current_value, 0) AS current_value, p.claimed_at,
                   CASE WHEN p.status = 'CLAIMED' THEN 'CLAIMED'
                        WHEN p.current_value >= t.target_value THEN 'CLAIMABLE'
                        ELSE 'IN_PROGRESS' END AS status
            FROM incentive_task t LEFT JOIN user_task_progress p ON p.task_id = t.id AND p.user_id = :owner
            WHERE t.enabled
            """;
    private final JdbcClient jdbc;
    private final TaskProgressRepository progress;

    private final Clock clock;
    private final AuditorAware<String> auditor;

    TaskStore(JdbcClient jdbc, TaskProgressRepository progress, Clock clock, AuditorAware<String> auditor) {
        this.jdbc = jdbc;
        this.progress = progress;
        this.clock = clock;
        this.auditor = auditor;
    }

    /** 显示启用的全部任务，即使本人尚无进度行。 */
    public List<TaskView> list(UUID owner) {
        return jdbc.sql(TASKS + " ORDER BY t.sort_order, t.id").param("owner", owner)
                .query((rs, row) -> view(rs)).list();
    }

    /** 领取后在写事务内读取结果，所用任务定义与已入账奖励一致。 */
    public TaskView view(TaskProgressId id) {
        return jdbc.sql(TASKS + " AND t.id = :task").param("owner", id.userId()).param("task", id.taskId())
                .query((rs, row) -> view(rs)).single();
    }

    /**
     * 共享锁阻止领取期间修改目标、停用任务或调整奖励，同时允许不同会员并行领取。
     * @throws ResourceNotFoundException 任务不存在或已停用
     */
    public TaskRule lockRule(UUID taskId) {
        return jdbc.sql("""
                SELECT target_value, reward_points, reward_reputation FROM incentive_task
                WHERE enabled AND id = ? FOR SHARE
                """).param(taskId).query(TaskRule.class).optional()
                .orElseThrow(() -> new ResourceNotFoundException("任务不存在"));
    }

    /** 首次同步与首次领取可能并发，先原子建立组合主键，再锁定同一条进度记录。 */
    public TaskProgress lockProgress(TaskProgressId id) {
        Timestamp created = Timestamp.from(clock.instant());
        String actor = auditor.getCurrentAuditor().orElse("system");
        jdbc.sql("""
                INSERT INTO user_task_progress(user_id, task_id, current_value, status,
                                               created_at, created_by, modified_at, modified_by)
                VALUES (?, ?, 0, 'IN_PROGRESS', ?, ?, ?, ?) ON CONFLICT (user_id, task_id) DO NOTHING
                """).params(id.userId(), id.taskId(), created, actor, created, actor).update();
        jdbc.sql("SELECT task_id FROM user_task_progress WHERE user_id = ? AND task_id = ? FOR UPDATE")
                .params(id.userId(), id.taskId()).query(UUID.class).single();
        return progress.findById(id).orElseThrow();
    }

    /** 在持锁事务内保存聚合版本。 */
    public void save(TaskProgress updated) {
        progress.save(updated);
    }

    private static TaskView view(ResultSet rs) throws SQLException {
        @Nullable Timestamp claimed = rs.getTimestamp("claimed_at");
        return new TaskView(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("title"),
                rs.getString("description"), rs.getInt("target_value"), rs.getLong("reward_points"),
                rs.getLong("reward_reputation"), rs.getInt("current_value"), TaskStatus.valueOf(rs.getString("status")),
                claimed == null ? null : claimed.toInstant());
    }
}
