package com.studentunion.identity.infrastructure.admin;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 账号行锁同时保护角色、会话与动态授权的治理操作；调用方须持有事务。 */
@Repository
public class AccountGovernanceStore {
    private final JdbcClient jdbc;

    AccountGovernanceStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 先取得全站同一把治理事务锁，再核对其他管理员，防止两名管理员并发降权产生写偏斜。 */
    public void lockAdministratorGovernance() {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended('identity:admin-governance', 0))")
                .query((rs, row) -> true).single();
    }

    /** 在治理锁内探测全部管理员角色，停用的管理员也阻止冷启动重新建号。 */
    public boolean hasAdministrator() {
        return jdbc.sql("SELECT EXISTS(SELECT 1 FROM user_role WHERE role='ADMIN')").query(Boolean.class).single();
    }

    /** 同一账号的治理操作都以根行作为锁锚点，锁成功后再读取角色等从表。 */
    public void lockAccount(UUID id) {
        jdbc.sql("SELECT id FROM user_account WHERE id=? FOR UPDATE").param(id).query(UUID.class)
                .optional().orElseThrow(() -> new ResourceNotFoundException("账号不存在"));
    }

    /** 只能在已锁定全站治理且目标即将失去有效管理员身份时调用。 */
    public void requireOtherActiveAdmin(UUID id) {
        boolean other = jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM user_account a JOIN user_role r ON r.user_id=a.id
                    WHERE a.id<>? AND a.status='ACTIVE' AND r.role='ADMIN')
                """).param(id).query(Boolean.class).single();
        if (!other) {
            throw new ConflictException("必须保留至少一名有效管理员");
        }
    }

    /** 只吊销尚有效的会话，返回本次实际吊销数，保留早先的吊销时间。 */
    public int revokeSessions(UUID id, Instant now) {
        Timestamp at = Timestamp.from(now);
        return jdbc.sql("""
                UPDATE user_session SET revoked_at=? WHERE user_id=? AND revoked_at IS NULL AND expires_at>?
                """).params(at, id, at).update();
    }

    /** 全量替换动态分城，保留仍有效授权的原始赋权人和时间。 */
    public void replaceCities(UUID id, Set<CityCode> cities, UUID actor, Instant now) {
        if (cities.isEmpty()) {
            jdbc.sql("DELETE FROM reviewer_city_grant WHERE user_id=?").param(id).update();
            return;
        }
        jdbc.sql("DELETE FROM reviewer_city_grant WHERE user_id=:id AND city_code NOT IN (:cities)")
                .param("id", id).param("cities", cities.stream().map(CityCode::value).toList()).update();
        for (CityCode city : cities) {
            jdbc.sql("""
                    INSERT INTO reviewer_city_grant(user_id,city_code,created_at,created_by) VALUES(?,?,?,?)
                    ON CONFLICT(user_id,city_code) DO NOTHING
                    """).params(id, city.value(), Timestamp.from(now), actor.toString()).update();
        }
    }

    /** 删除 Telegram 绑定，邀请归因及历史奖励继续保留。 */
    public void unbindTelegram(UUID id) {
        if (jdbc.sql("DELETE FROM external_identity WHERE user_id=? AND provider='TELEGRAM'").param(id).update() == 0) {
            throw new ResourceNotFoundException("账号尚未绑定 Telegram");
        }
    }
}
