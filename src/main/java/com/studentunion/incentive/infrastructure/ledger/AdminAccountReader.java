package com.studentunion.incentive.infrastructure.ledger;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.incentive.api.PointsLedgerSummary;
import com.studentunion.incentive.application.ledger.view.AdjustmentReceipt;
import com.studentunion.incentive.application.ledger.view.AdminAccountSnapshot;
import com.studentunion.incentive.application.ledger.view.ReputationEntry;
import com.studentunion.incentive.domain.adjustment.AdjustmentDirection;
import com.studentunion.incentive.domain.adjustment.AdjustmentKind;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.jdbc.JdbcListQuery;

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
                SELECT user_id, available_points, frozen_points, reputation_score, approved_report_count, version
                FROM incentive_account WHERE user_id = ?
                """).param(userId).query(AdminAccountSnapshot.class).optional()
                .orElseGet(() -> new AdminAccountSnapshot(userId, 0, 0, 0, 0, 0));
    }

    /**
     * 私聊在已提交读事务中持有操作员锁，余额和最近五笔流水须由同一条语句读取。
     * 未开户返回零余额，只有信誉流水时仍保留账户余额且积分明细为空。
     */
    public IncentiveAccountSnapshot withRecentPoints(UUID userId) {
        return jdbc.sql("""
                SELECT a.available_points, a.frozen_points, a.reputation_score,
                       p.id, p.entry_type, p.available_delta, p.frozen_delta, p.occurred_at
                FROM incentive_account a
                LEFT JOIN LATERAL (
                    SELECT id, entry_type, available_delta, frozen_delta, occurred_at
                    FROM points_ledger WHERE user_id = a.user_id
                    ORDER BY occurred_at DESC, id DESC LIMIT 5
                ) p ON true
                WHERE a.user_id = :owner
                ORDER BY p.occurred_at DESC, p.id DESC
                """).param("owner", userId).query(rs -> {
            if (!rs.next()) {
                return new IncentiveAccountSnapshot(userId, 0, 0, 0, List.of());
            }
            long available = rs.getLong("available_points");
            long frozen = rs.getLong("frozen_points");
            long reputation = rs.getLong("reputation_score");
            List<PointsLedgerSummary> entries = new ArrayList<>();
            do {
                UUID id = rs.getObject("id", UUID.class);
                if (id != null) {
                    entries.add(new PointsLedgerSummary(id, rs.getString("entry_type"),
                            rs.getLong("available_delta"), rs.getLong("frozen_delta"),
                            rs.getTimestamp("occurred_at").toInstant()));
                }
            } while (rs.next());
            return new IncentiveAccountSnapshot(userId, available, frozen, reputation, entries);
        });
    }

    /** 信誉奖励和人工订正一并按发生时间与 UUID 倒序展示。 */
    public PageResult<ReputationEntry> reputation(UUID userId, PageQuery page) {
        JdbcListQuery query = new JdbcListQuery("FROM reputation_event WHERE user_id = :owner",
                "occurred_at DESC, id DESC", sql -> jdbc.sql(sql).param("owner", userId));
        return query.readPage("""
                id, event_type, delta, balance_after, reference_type, reference_id, description, occurred_at
                """, page, (rs, row) -> new ReputationEntry(
                rs.getObject("id", UUID.class), rs.getString("event_type"), rs.getLong("delta"),
                rs.getLong("balance_after"), rs.getString("reference_type"),
                rs.getObject("reference_id", UUID.class), rs.getString("description"),
                rs.getTimestamp("occurred_at").toInstant()));
    }

    /**
     * 从不可变分录的差额与终值还原首次回执。跨两本账查键才能识别误用相同键的请求。
     * @throws ConflictException 已登记键未指向可重放的人工分录
     */
    public AdjustmentReceipt postedReceipt(String key) {
        return jdbc.sql("""
                SELECT id, user_id, 'POINTS' AS kind, available_delta AS delta, available_balance_after AS balance
                FROM points_ledger WHERE idempotency_key = :key AND entry_type IN ('MANUAL_CREDIT', 'MANUAL_DEBIT')
                UNION ALL
                SELECT id, user_id, 'REPUTATION' AS kind, delta, balance_after AS balance
                FROM reputation_event WHERE idempotency_key = :key AND event_type IN ('MANUAL_CREDIT', 'MANUAL_DEBIT')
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
