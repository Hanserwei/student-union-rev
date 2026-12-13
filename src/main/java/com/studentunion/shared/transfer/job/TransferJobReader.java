package com.studentunion.shared.transfer.job;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.JdbcListQuery;
import com.studentunion.shared.transfer.TransferFormat;
import com.studentunion.shared.transfer.TransferProperties;

/** 查询任务元数据与待领取标识。过期附件即使尚未清扫也不能下载。 */
@Service
public class TransferJobReader {
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock;
    private final TransferProperties config;

    TransferJobReader(JdbcClient jdbc, JsonMapper json, Clock clock, TransferProperties config) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
        this.config = config;
    }

    /** 获取管理员可见详情；缺失标识返回 404。 */
    public TransferJobView detail(UUID id) {
        return jdbc.sql("SELECT * FROM admin_data_transfer_job WHERE id = ?").param(id).query(this::view)
                .optional().orElseThrow(() -> new ResourceNotFoundException("传输任务不存在"));
    }

    /** 在同一快照内确定总数与当前页，按提交时间与 UUID 稳定倒序。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<TransferJobView> list(@Nullable TransferStatus status, @Nullable UUID creator, PageQuery page) {
        StringBuilder from = new StringBuilder(" FROM admin_data_transfer_job WHERE true");
        Map<String, Object> params = new HashMap<>();
        if (status != null) {
            from.append(" AND status = :status");
            params.put("status", status.name());
        }
        if (creator != null) {
            from.append(" AND created_by = :creator");
            params.put("creator", creator);
        }
        return new JdbcListQuery(from.toString(), "created_at DESC, id DESC", sql -> jdbc.sql(sql).params(params))
                .readPage("*", page, this::view);
    }

    /** 每次最多读取空余执行槽位数量的排队任务。 */
    public List<UUID> pending(TransferDirection direction, int limit) {
        return jdbc.sql("""
                SELECT id FROM admin_data_transfer_job WHERE direction = ? AND status = 'PENDING'
                ORDER BY created_at, id LIMIT ?
                """).params(direction.name(), limit).query(UUID.class).list();
    }

    /** 新调度器取得工作卷独占锁后，恢复上一个进程遗留的运行记录。 */
    public List<UUID> interrupted() {
        return jdbc.sql("SELECT id FROM admin_data_transfer_job WHERE status = 'RUNNING'").query(UUID.class).list();
    }

    /** 按保留期限定位一批已发布附件，包括上次删除文件后尚未清除引用的任务。 */
    public List<UUID> expired(Instant cutoff) {
        return jdbc.sql("""
                SELECT id FROM admin_data_transfer_job WHERE finished_at <= ?
                    AND (result_file_path IS NOT NULL OR error_file_path IS NOT NULL)
                ORDER BY finished_at LIMIT 500
                """).param(Timestamp.from(cutoff)).query(UUID.class).list();
    }

    /** 对孤立目录复核数据库状态，排除长时间运行以及刚完成但目录时间较早的任务。 */
    public boolean reclaimable(UUID id, Instant cutoff) {
        return jdbc.sql("""
                SELECT NOT EXISTS (SELECT 1 FROM admin_data_transfer_job WHERE id = ?
                    AND (finished_at IS NULL OR finished_at > ?))
                """).params(id, Timestamp.from(cutoff)).query(Boolean.class).single();
    }

    /** 运行中标记单独读取，游标批次边界无需反序列化元数据。 */
    public boolean running(UUID id) {
        return jdbc.sql("SELECT status = 'RUNNING' FROM admin_data_transfer_job WHERE id = ?")
                .param(id).query(Boolean.class).single();
    }

    private TransferJobView view(ResultSet row, int index) throws SQLException {
        Instant finish = instant(row, "finished_at");
        boolean retained = finish != null && finish.plus(config.retention()).isAfter(clock.instant());
        return new TransferJobView(
                row.getObject("id", UUID.class), TransferDirection.valueOf(row.getString("direction")),
                row.getString("dataset"), TransferFormat.valueOf(row.getString("format")),
                json.readValue(row.getString("params_json"), TransferParameters.class),
                TransferStatus.valueOf(row.getString("status")),
                row.getObject("total_rows", Long.class), row.getLong("processed_rows"), row.getLong("failed_rows"),
                retained && row.getString("result_file_path") != null,
                retained && row.getString("error_file_path") != null,
                row.getLong("file_size_bytes"), row.getObject("duration_ms", Long.class),
                row.getObject("created_by", UUID.class), row.getString("trace_id"), row.getString("error_message"),
                row.getTimestamp("created_at").toInstant(), instant(row, "started_at"), finish, row.getLong("version"));
    }

    private static @Nullable Instant instant(ResultSet row, String name) throws SQLException {
        Timestamp value = row.getTimestamp(name);
        return value == null ? null : value.toInstant();
    }
}
