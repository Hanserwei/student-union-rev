package com.studentunion.incentive.infrastructure.personal;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.incentive.application.personal.view.PointsLedgerEntry;
import com.studentunion.incentive.domain.badge.BadgeDefinition;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

/** 徽章规则和个人流水的白名单查询。 */
@Repository
public class PersonalIncentiveReader {
    private final JdbcClient jdbc;

    PersonalIncentiveReader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 徽章页面与账户汇总共用启用顺序。 */
    public List<BadgeDefinition> badges() {
        return jdbc.sql("""
                SELECT code, tier_level, name, description, required_reputation, icon_key
                FROM badge_definition WHERE enabled ORDER BY tier_level
                """).query(BadgeDefinition.class).list();
    }

    /** 汇总实际到账的邀请奖励，保持异步到账与历史规则变更后展示一致。 */
    public long referralPoints(UUID owner) {
        return jdbc.sql("SELECT COALESCE(sum(available_delta),0) FROM points_ledger WHERE user_id=? AND entry_type='REFERRAL_REWARD'")
                .param(owner).query(Long.class).single();
    }

    /** 仅查询本人的变动，发生时间相同时用主键确定翻页顺序。 */
    public PageResult<PointsLedgerEntry> ledger(UUID owner, PageQuery page) {
        long total = jdbc.sql("SELECT count(*) FROM points_ledger WHERE user_id = ?")
                .param(owner).query(Long.class).single();
        List<PointsLedgerEntry> rows = jdbc.sql("""
                SELECT id, entry_type, available_delta, frozen_delta, available_balance_after, frozen_balance_after,
                       reference_type, reference_id, description, occurred_at
                FROM points_ledger WHERE user_id = ? ORDER BY occurred_at DESC, id DESC LIMIT ? OFFSET ?
                """).params(owner, page.size(), page.offset()).query((rs, row) -> new PointsLedgerEntry(
                        rs.getObject("id", UUID.class), rs.getString("entry_type"),
                        rs.getLong("available_delta"), rs.getLong("frozen_delta"),
                        rs.getLong("available_balance_after"), rs.getLong("frozen_balance_after"),
                        rs.getString("reference_type"), rs.getObject("reference_id", UUID.class),
                        rs.getString("description"), rs.getTimestamp("occurred_at").toInstant())).list();
        return new PageResult<>(rows, page, total);
    }
}
