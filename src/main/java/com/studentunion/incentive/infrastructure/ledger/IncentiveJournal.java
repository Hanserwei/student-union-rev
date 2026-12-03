package com.studentunion.incentive.infrastructure.ledger;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.AuditorAware;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.incentive.PointsStanding;
import com.studentunion.incentive.domain.account.PointsEntryType;
import com.studentunion.incentive.domain.account.PostingReference;
import com.studentunion.incentive.domain.account.ReputationEventType;

/** 追加双账本和业务去重凭据；所有调用均加入用例的数据库事务。 */
@Repository
public class IncentiveJournal {
    private final JdbcClient jdbc;
    private final Clock clock;
    private final AuditorAware<String> auditor;

    IncentiveJournal(JdbcClient jdbc, Clock clock, AuditorAware<String> auditor) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.auditor = auditor;
    }

    /** 通过唯一主键串行化首次开户，随后调用方取得真实账户行锁。 */
    public void openIfAbsent(UUID userId) {
        Timestamp created = Timestamp.from(clock.instant());
        String actor = auditor.getCurrentAuditor().orElse("system");
        jdbc.sql("""
                INSERT INTO incentive_account (user_id,created_at,created_by,modified_at,modified_by)
                VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING
                """).params(userId, created, actor, created, actor).update();
    }

    /** 每个监听器只接受一次同一事件或同一业务对象，去重凭据随业务失败一起回滚。 */
    public boolean consume(String consumer, UUID eventId, UUID businessId, Instant consumedAt) {
        boolean first = jdbc.sql("""
                INSERT INTO incentive_event_consumption (consumer_name,event_id,business_id,consumed_at)
                VALUES (?,?,?,?) ON CONFLICT DO NOTHING
                """).params(consumer, eventId, businessId, Timestamp.from(consumedAt)).update() == 1;
        if (!first) {
            // 上游可用新的事件标识重放同一业务事实。保留该投递的回执，只有首次事实授权发奖。
            jdbc.sql("""
                    INSERT INTO incentive_event_consumption (consumer_name,event_id,business_id,consumed_at,first_delivery)
                    VALUES (?,?,?,?,false) ON CONFLICT (consumer_name,event_id) DO NOTHING
                    """).params(consumer, eventId, businessId, Timestamp.from(consumedAt)).update();
        }
        return first;
    }

    /** 已成功分录无需进入资金行锁区，跨账户、跨账本共享同一业务键索引。 */
    public boolean posted(String key) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM incentive_journal_key WHERE idempotency_key=?)")
                .param(key).query(Boolean.class).single();
    }

    /**
     * 按账户行、业务键的顺序取得事务锁。不同会员误用同一键也只允许第一个事务入账。
     * 锁和读须分两个语句，使等候者在 READ COMMITTED 下读到刚提交的分录。
     */
    public boolean lockUnpostedKey(String key) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(?, 732941))")
                .param(key).query((rs, row) -> true).single();
        return !posted(key);
    }

    /** 记录聚合实际发生的双向差额与终值，同一分录的冻结和可用两端始终一起写入。 */
    public void appendPoints(PointsStanding before, PointsStanding after, PointsEntryType type, PostingReference ref) {
        appendPoints(before, after, type, ref, type.description());
    }

    /** 追加指定业务说明，返回实际的分录标识，供人工订正回执与审计关联。 */
    public UUID appendPoints(PointsStanding before, PointsStanding after, PointsEntryType type, PostingReference ref,
            String description) {
        UUID entryId = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO points_ledger (id,user_id,entry_type,available_delta,frozen_delta,available_balance_after,
                    frozen_balance_after,idempotency_key,reference_type,reference_id,description,occurred_at)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                """).params(entryId, after.userId(), type.name(), after.availablePoints() - before.availablePoints(),
                        after.frozenPoints() - before.frozenPoints(), after.availablePoints(), after.frozenPoints(),
                        ref.key(), type.referenceType(), ref.referenceId(), description, Timestamp.from(ref.occurredAt())).update();
        return entryId;
    }

    /** 信誉使用独立流水，只保存信誉增量和变更后的信誉值。 */
    public void appendReputation(PointsStanding after, ReputationEventType type, long delta, PostingReference ref) {
        appendReputation(after, type, delta, ref, type.description());
    }

    /** 记录有符号信誉差额及说明，并返回用于追踪的不可变分录标识。 */
    public UUID appendReputation(PointsStanding after, ReputationEventType type, long delta, PostingReference ref,
            String description) {
        UUID entryId = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO reputation_event (id,user_id,event_type,delta,balance_after,idempotency_key,
                    reference_type,reference_id,description,occurred_at) VALUES (?,?,?,?,?,?,?,?,?,?)
                """).params(entryId, after.userId(), type.name(), delta, after.reputationScore(), ref.key(),
                        type.referenceType(), ref.referenceId(), description, Timestamp.from(ref.occurredAt())).update();
        return entryId;
    }
}
