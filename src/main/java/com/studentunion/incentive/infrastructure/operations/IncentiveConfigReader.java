package com.studentunion.incentive.infrastructure.operations;

import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.operations.view.AdminActivity;
import com.studentunion.incentive.application.operations.view.AdminBadge;
import com.studentunion.incentive.application.operations.view.AdminTask;
import com.studentunion.incentive.domain.activity.ActivityPublication;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 运营配置读取显式选择可展示列，列表和记录数取自同一快照。 */
@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class IncentiveConfigReader {
    private static final String ACTIVITY_COLUMNS =
            "id,title,summary,body,cover_url,starts_at,ends_at,publish_status,sort_order,version";
    private static final String TASKS = """
            SELECT t.id,t.code,t.title,t.description,t.target_value,t.reward_points,t.reward_reputation,
                t.enabled,t.sort_order,t.version, count(p.user_id) AS claimed_count
            FROM incentive_task t LEFT JOIN user_task_progress p ON p.task_id=t.id AND p.status='CLAIMED'
            """;
    private final JdbcClient jdbc;

    IncentiveConfigReader(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** 按发布状态分页；省略状态可查看草稿、发布中和归档活动。 */
    public PageResult<AdminActivity> activities(@Nullable ActivityPublication status, PageQuery page) {
        String from = " FROM incentive_activity WHERE (CAST(:status AS text) IS NULL OR publish_status = :status)";
        String filter = status == null ? null : status.name();
        long total = jdbc.sql("SELECT count(*)" + from).param("status", filter).query(Long.class).single();
        String order = " ORDER BY sort_order ASC, created_at DESC, id DESC LIMIT :size OFFSET :offset";
        List<AdminActivity> items = jdbc.sql("SELECT " + ACTIVITY_COLUMNS + from + order)
                .param("status", filter).param("size", page.size()).param("offset", page.offset())
                .query(AdminActivity.class).list();
        return new PageResult<>(items, page, total);
    }

    /** 领取量由已提交的会员任务进度汇总，每个会员每个任务只计一次。 */
    public List<AdminTask> tasks() {
        return jdbc.sql(TASKS + " GROUP BY t.id ORDER BY t.sort_order,t.id").query(AdminTask.class).list();
    }

    /** 读取所有发布状态的活动资料与版本，缺失时返回 404。 */
    public AdminActivity activity(UUID id) {
        return jdbc.sql("SELECT " + ACTIVITY_COLUMNS + " FROM incentive_activity WHERE id=:id")
                .param("id", id).query(AdminActivity.class).optional()
                .orElseThrow(() -> new ResourceNotFoundException("活动不存在"));
    }

    /** 读取规则、实际领取人数与当前版本，缺失时返回 404。 */
    public AdminTask task(UUID id) {
        return jdbc.sql(TASKS + " WHERE t.id=:id GROUP BY t.id").param("id", id).query(AdminTask.class).optional()
                .orElseThrow(() -> new ResourceNotFoundException("任务不存在"));
    }

    /** 返回按固有级别排序的四枚徽章，包括当前停用的配置。 */
    public List<AdminBadge> badges() {
        return jdbc.sql("""
                SELECT code,tier_level,name,description,required_reputation,icon_key,enabled,version
                FROM badge_definition ORDER BY tier_level
                """).query(AdminBadge.class).list();
    }
}
