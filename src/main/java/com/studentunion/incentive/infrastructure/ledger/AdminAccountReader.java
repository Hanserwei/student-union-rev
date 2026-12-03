package com.studentunion.incentive.infrastructure.ledger;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.incentive.application.ledger.view.AdjustmentReceipt;
import com.studentunion.incentive.application.ledger.view.AdminAccountSnapshot;
import com.studentunion.incentive.application.ledger.view.ReputationEntry;
import com.studentunion.incentive.domain.adjustment.AdjustmentDirection;
import com.studentunion.incentive.domain.adjustment.AdjustmentKind;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;

/** 管理员跨会员核账使用的只读投影。每本账的余额均取自对应分录。 */
@Repository
public class AdminAccountReader {
    private final JdbcClient jdbc;

    AdminAccountReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 未开户返回零值，读取不会产生账户。 */
    public AdminAccountSnapshot snapshot(UUID userId) {
        return jdbc.sql("""
                SELECT user_id,available_points,frozen_points,reputation_score,approved_report_count,version
                FROM incentive_account WHERE user_id=?
                """).param(userId).query(AdminAccountSnapshot.class).optional()
                .orElseGet(() -> new AdminAccountSnapshot(userId, 0, 0, 0, 0, 0));
    }

    /** 信誉奖励和人工订正一并按发生时间与 UUID 倒序展示。 */
    public PageResult<ReputationEntry> reputation(UUID userId, PageQuery page) {
        long count = jdbc.sql("SELECT count(*) FROM reputation_event WHERE user_id=?")
                .param(userId).query(Long.class).single();
        List<ReputationEntry> entries = jdbc.sql("""
                SELECT id,event_type,delta,balance_after,reference_type,reference_id,description,occurred_at
                FROM reputation_event WHERE user_id=? ORDER BY occurred_at DESC,id DESC LIMIT ? OFFSET ?
                """).params(userId, page.size(), page.offset()).query((rs, row) -> new ReputationEntry(
                        rs.getObject("id", UUID.class), rs.getString("event_type"), rs.getLong("delta"),
                        rs.getLong("balance_after"), rs.getString("reference_type"),
                        rs.getObject("reference_id", UUID.class), rs.getString("description"),
                        rs.getTimestamp("occurred_at").toInstant())).list();
        return new PageResult<>(entries, page, count);
    }

    /**
     * 从不可变分录的差额与终值还原首次回执。跨两本账查键才能识别误用相同键的请求。
     * @throws ConflictException 已登记键未指向可重放的人工分录
     */
    public AdjustmentReceipt postedReceipt(String key) {
        return jdbc.sql("""
                SELECT id,user_id,'POINTS' AS kind,available_delta AS delta,available_balance_after AS balance
                FROM points_ledger WHERE idempotency_key=:key AND entry_type IN ('MANUAL_CREDIT','MANUAL_DEBIT')
                UNION ALL
                SELECT id,user_id,'REPUTATION' AS kind,delta,balance_after AS balance
                FROM reputation_event WHERE idempotency_key=:key AND event_type IN ('MANUAL_CREDIT','MANUAL_DEBIT')
                """).param("key", key).query((rs, row) -> {
                    long delta = rs.getLong("delta");
                    long after = rs.getLong("balance");
                    return new AdjustmentReceipt(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                            AdjustmentKind.valueOf(rs.getString("kind")),
                            delta > 0 ? AdjustmentDirection.CREDIT : AdjustmentDirection.DEBIT,
                            Math.abs(delta), after - delta, after);
                }).optional().orElseThrow(() -> new ConflictException("该幂等键已被其他分录使用"));
    }
}
