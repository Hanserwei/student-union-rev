package com.studentunion.media.infrastructure.admin;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.media.application.admin.view.EvidenceAccessAction;
import com.studentunion.media.application.admin.view.EvidenceAccessEntry;
import com.studentunion.media.application.admin.view.EvidenceAccessFilter;
import com.studentunion.media.application.admin.view.MediaJobStatus;
import com.studentunion.media.application.admin.view.MediaJobSummary;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.JdbcListQuery;

/** 任务和访问流水均只选取运维字段。列表总数和当前页使用同一 PostgreSQL 快照。 */
@Repository
public class MediaOpsReader {
    // 历史任务的 last_error 为自由文本，异常消息可能含物理文件名；页面只需区分处理失败与无故障。
    private static final String JOB_COLUMNS = """
            j.id,j.asset_id,j.job_type,j.status,j.attempts,j.max_attempts,
            CASE WHEN j.last_error IS NOT NULL THEN '凭证读取或重编码失败' END AS last_error,
            j.next_run_at,a.city_code,a.bound_owner_id,a.processing_status,a.retention_expires_at,
            a.purged_at,j.created_at,j.updated_at""";
    private static final String PRIVATE_JOBS = " " + """
            FROM media_asset a JOIN media_processing_job j ON j.asset_id=a.id
            WHERE a.access_level='PRIVATE_REVIEW_EVIDENCE'""";
    private static final String ACCESS_COLUMNS = """
            id,asset_id,report_id,actor_user_id,actor_roles,city_code,action,granted,
            CASE WHEN reason IN ('权限校验通过','缺少城市审核授权','材料不可读取','认领校验失败','缺少审核角色或城市授权')
                 THEN reason WHEN granted THEN '已允许' ELSE '已拒绝' END AS reason,
            trace_id,occurred_at""";
    private final JdbcClient jdbc;

    MediaOpsReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 各筛选条件取交集，最近变动的任务在前。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<MediaJobSummary> jobs(@Nullable MediaJobStatus status, @Nullable CityCode city,
            @Nullable UUID assetId, PageQuery page) {
        StringBuilder from = new StringBuilder(PRIVATE_JOBS);
        Map<String, Object> params = new HashMap<>();
        condition(from, params, "j.status", "=", "status", status == null ? null : status.name());
        condition(from, params, "a.city_code", "=", "city", city == null ? null : city.value());
        condition(from, params, "j.asset_id", "=", "asset", assetId);
        return page(JOB_COLUMNS, from, "j.updated_at DESC,j.id DESC", params, page, MediaOpsReader::job);
    }

    /**
     * 与销毁一致，先锁定资产，再锁定任务。在等待其他事务后重新读取任务状态，供重试守卫判断。
     * @throws ResourceNotFoundException 私有任务或关联资产已不存在
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public MediaJobSummary lockJob(UUID jobId) {
        jdbc.sql("SELECT a.id" + PRIVATE_JOBS + " AND j.id=? FOR UPDATE OF a").param(jobId)
                .query(UUID.class).optional().orElseThrow(MediaOpsReader::missingJob);
        return readJob(jobId, " FOR UPDATE OF j");
    }

    /** 返回事务内重置后的任务与资产状态。 */
    public MediaJobSummary job(UUID jobId) {
        return readJob(jobId, "");
    }

    /** 按凭证访问发生时间和标识倒序，在同一快照核对授权决定与操作者。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<EvidenceAccessEntry> auditLogs(EvidenceAccessFilter filter, PageQuery page) {
        JdbcListQuery query = accessQuery(filter);
        long total = query.count();
        List<EvidenceAccessEntry> entries = query.page(ACCESS_COLUMNS, page).query(MediaOpsReader::access).list();
        return new PageResult<>(entries, page, total);
    }

    /** 访问台账仅披露授权元数据，私有对象键和历史自由文本原因均不进入下载投影。 */
    public JdbcClient.StatementSpec exportAccess(EvidenceAccessFilter filter, int limit) {
        return accessQuery(filter).first("""
                id, asset_id, report_id, actor_user_id, array_to_string(actor_roles, ',') AS actor_roles,
                city_code, action, granted, trace_id, occurred_at AS occurred_at_utc
                """, limit);
    }

    private JdbcListQuery accessQuery(EvidenceAccessFilter filter) {
        StringBuilder from = new StringBuilder(" FROM media_access_audit_log WHERE true");
        Map<String, Object> params = new HashMap<>();
        condition(from, params, "asset_id", "=", "asset", filter.assetId());
        condition(from, params, "report_id", "=", "report", filter.reportId());
        condition(from, params, "actor_user_id", "=", "actor", filter.actorUserId());
        condition(from, params, "city_code", "=", "city", filter.city() == null ? null : filter.city().value());
        condition(from, params, "action", "=", "action", filter.action() == null ? null : filter.action().name());
        condition(from, params, "granted", "=", "granted", filter.granted());
        condition(from, params, "occurred_at", ">=", "start", filter.from() == null ? null : Timestamp.from(filter.from()));
        condition(from, params, "occurred_at", "<", "end", filter.to() == null ? null : Timestamp.from(filter.to()));
        return new JdbcListQuery(from.toString(), "occurred_at DESC,id DESC", sql -> jdbc.sql(sql).params(params));
    }

    private MediaJobSummary readJob(UUID jobId, String lock) {
        return jdbc.sql("SELECT " + JOB_COLUMNS + PRIVATE_JOBS + " AND j.id=?" + lock)
                .param(jobId).query(MediaOpsReader::job).optional().orElseThrow(MediaOpsReader::missingJob);
    }

    private static ResourceNotFoundException missingJob() {
        return new ResourceNotFoundException("找不到凭证处理任务");
    }

    private static void condition(StringBuilder from, Map<String, Object> params, String column, String operator,
            String parameter, @Nullable Object value) {
        if (value != null) {
            from.append(" AND ").append(column).append(operator).append(':').append(parameter);
            params.put(parameter, value);
        }
    }

    private <T> PageResult<T> page(String columns, StringBuilder from, String order, Map<String, Object> params,
            PageQuery page, RowMapper<T> mapper) {
        long total = jdbc.sql("SELECT count(*)" + from).params(params).query(Long.class).single();
        List<T> items = jdbc.sql("SELECT " + columns + from + " ORDER BY " + order + " LIMIT :size OFFSET :offset")
                .params(params).param("size", page.size()).param("offset", page.offset()).query(mapper).list();
        return new PageResult<>(items, page, total);
    }

    private static MediaJobSummary job(ResultSet row, int index) throws SQLException {
        Timestamp purged = row.getTimestamp("purged_at");
        return new MediaJobSummary(row.getObject("id", UUID.class), row.getObject("asset_id", UUID.class),
                row.getString("job_type"), MediaJobStatus.valueOf(row.getString("status")), row.getInt("attempts"),
                row.getInt("max_attempts"), row.getString("last_error"), row.getTimestamp("next_run_at").toInstant(),
                row.getString("city_code"), row.getObject("bound_owner_id", UUID.class), row.getString("processing_status"),
                row.getTimestamp("retention_expires_at").toInstant(), purged == null ? null : purged.toInstant(),
                row.getTimestamp("created_at").toInstant(), row.getTimestamp("updated_at").toInstant());
    }

    private static EvidenceAccessEntry access(ResultSet row, int index) throws SQLException {
        return new EvidenceAccessEntry(row.getObject("id", UUID.class), row.getObject("asset_id", UUID.class),
                row.getObject("report_id", UUID.class), row.getObject("actor_user_id", UUID.class),
                List.of((String[]) row.getArray("actor_roles").getArray()), row.getString("city_code"),
                EvidenceAccessAction.valueOf(row.getString("action")), row.getBoolean("granted"), row.getString("reason"),
                row.getString("trace_id"), row.getTimestamp("occurred_at").toInstant());
    }
}
