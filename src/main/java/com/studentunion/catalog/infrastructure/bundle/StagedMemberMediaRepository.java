package com.studentunion.catalog.infrastructure.bundle;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.catalog.domain.profile.StagedMediaClaim;
import com.studentunion.catalog.domain.profile.StagedMemberMedia;
import com.studentunion.shared.error.BusinessException;

/** 私有暂存登记与原子认领。行锁持续到档案和进度共同提交，清理器只能处理未被认领的到期行。 */
@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class StagedMemberMediaRepository {
    private static final String AVAILABLE = """
            SELECT media_type, sha256, expires_at FROM catalog_staged_member_media
            WHERE id = ? AND created_by = ? AND expires_at > ?
            """;

    private final JdbcClient jdbc;

    StagedMemberMediaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 登记由当前管理员独占的一次性实拍标识，回滚时由文件存储同步补偿。 */
    public void register(UUID owner, StagedMemberMedia media) {
        jdbc.sql("""
                INSERT INTO catalog_staged_member_media (id, created_by, media_type, sha256, expires_at)
                VALUES (?, ?, ?, ?, ?)
                """).params(media.stagedMediaId(), owner, media.mediaType().name(), media.sha256(),
                Timestamp.from(media.expiresAt())).update();
    }

    /**
     * 预检仅读取当前摘要，清理退避不延长认领窗口。
     * @throws BusinessException 标识失效或不属于本次提交者
     */
    public StagedMemberMedia requireAvailable(StagedMediaClaim claim, Instant now) {
        return read(jdbc.sql(AVAILABLE), claim, now);
    }

    /**
     * 正式导入持有暂存行锁至本行提交，避免核验原件时被销毁。
     * @throws BusinessException 标识失效或不属于本次提交者
     */
    public StagedMemberMedia lockAvailable(StagedMediaClaim claim, Instant now) {
        return read(jdbc.sql(AVAILABLE + " FOR UPDATE"), claim, now);
    }

    /**
     * 文件核验可能跨过到期点，取得锁后仍须按认领时刻条件删除。
     * @throws BusinessException 核验期间暂存已失效
     */
    public void claim(StagedMediaClaim claim, Instant now) {
        if (jdbc.sql("""
                DELETE FROM catalog_staged_member_media WHERE id = ? AND created_by = ? AND expires_at > ?
                """).params(claim.mediaId(), claim.ownerId(), Timestamp.from(now)).update() != 1) {
            throw new BusinessException("暂存实拍已失效，请重新上传");
        }
    }

    /** 优先领取等待最久的可清理记录，退避结束的失败件排在更早已到期的未处理件之后。 */
    public List<UUID> lockExpired(Instant now) {
        return jdbc.sql("""
                SELECT id FROM catalog_staged_member_media
                WHERE coalesce(next_cleanup_at, expires_at) <= ?
                ORDER BY coalesce(next_cleanup_at, expires_at), id LIMIT 100 FOR UPDATE SKIP LOCKED
                """).param(Timestamp.from(now)).query(UUID.class).list();
    }

    /** 仅在已锁定的到期原件确认删除或缺失后清除登记。 */
    public void removeExpired(UUID id, Instant now) {
        jdbc.sql("DELETE FROM catalog_staged_member_media WHERE id = ? AND expires_at <= ?")
                .params(id, Timestamp.from(now)).update();
    }

    /** 清理失败从五分钟开始指数退避，最长六小时。原到期时刻保持不变。 */
    public void postpone(UUID id, Instant now) {
        jdbc.sql("""
                UPDATE catalog_staged_member_media
                SET next_cleanup_at = CAST(:now AS timestamptz) + least(interval '6 hours',
                        interval '5 minutes' * (1 << least(cleanup_failures, 7))),
                    cleanup_failures = cleanup_failures + 1
                WHERE id = :id AND expires_at <= :now
                """).param("now", Timestamp.from(now)).param("id", id).update();
    }

    private static StagedMemberMedia read(JdbcClient.StatementSpec query, StagedMediaClaim claim, Instant now) {
        return query
                .params(claim.mediaId(), claim.ownerId(), Timestamp.from(now))
                .query((row, index) -> new StagedMemberMedia(claim.mediaId(),
                        MediaType.valueOf(row.getString("media_type")),
                        row.getString("sha256"), row.getTimestamp("expires_at").toInstant()))
                .optional().orElseThrow(() -> new BusinessException("暂存实拍不存在、已过期、已认领或不属于提交人"));
    }
}
