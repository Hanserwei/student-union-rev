package com.studentunion.identity.application.telegram;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.domain.referral.UserReferralRepository;
import com.studentunion.shared.error.ConflictException;

/** 外部身份归属与邀请资格在同一事务内变更；两个唯一键分别保护外部账号与站内账号。 */
@Service
public class TelegramBindings {
    private final JdbcClient jdbc;
    private final UserReferralRepository referrals;
    private final Clock clock;

    TelegramBindings(JdbcClient jdbc, UserReferralRepository referrals, Clock clock) {
        this.jdbc = jdbc;
        this.referrals = referrals;
        this.clock = clock;
    }

    /** 返回 Telegram 的已绑定账号，包括停用账号，防止停用身份重新注册。 */
    public Optional<UUID> owner(String externalId) {
        return jdbc.sql("SELECT user_id FROM external_identity WHERE provider='TELEGRAM' AND external_user_id=?")
                .param(externalId).query(UUID.class).optional();
    }

    /**
     * 在已核对归属并取得账号共享锁的登录事务中刷新绑定照片。按签发时间比较，避免延迟回调恢复旧照片；
     * 同秒签发的响应没有可区分新旧的序号，保留先接受的快照。
     */
    public void refreshPhoto(UUID owner, TelegramProfile profile) {
        jdbc.sql("""
                UPDATE external_identity SET external_avatar_url=:photo, photo_auth_date=:issued,
                    modified_at=:now, modified_by=:actor, version=version+1
                WHERE user_id=:owner AND provider='TELEGRAM' AND external_user_id=:external
                    AND coalesce(photo_auth_date, date_trunc('second', verified_at)) < :issued
                """).param("photo", profile.avatarUrl()).param("issued", Timestamp.from(profile.authDate()))
                .param("now", Timestamp.from(clock.instant())).param("actor", owner.toString())
                .param("owner", owner).param("external", profile.externalUserId()).update();
    }

    /** 仅接受已验签或由一次性回流令牌恢复的资料。绑定成功后立即激活该账号的待生效邀请。 */
    @Transactional
    public void bind(UUID owner, TelegramProfile profile) {
        Instant now = clock.instant();
        Timestamp verified = Timestamp.from(now);
        // 绑定也改变治理详情。先锁住账号并推进版本，使旧详情上的解绑命令不能删除新绑定。
        int active = jdbc.sql("""
                UPDATE user_account SET version=version+1, modified_at=?, modified_by=?
                WHERE id=? AND status='ACTIVE'
                """).params(verified, owner.toString(), owner).update();
        if (active == 0) {
            throw new ConflictException("账号当前不能绑定 Telegram");
        }
        int inserted = jdbc.sql("""
                INSERT INTO external_identity(id,user_id,provider,external_user_id,external_username,external_display_name,
                    external_avatar_url,photo_auth_date,verified_at,created_at,modified_at,created_by,modified_by)
                VALUES(?,?,'TELEGRAM',?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
                """).params(UUID.randomUUID(), owner, profile.externalUserId(), profile.username(), profile.displayName(),
                        profile.avatarUrl(), Timestamp.from(profile.authDate()), verified, verified, verified,
                        owner.toString(), owner.toString()).update();
        if (inserted == 0) {
            throw new ConflictException("Telegram 身份绑定冲突");
        }
        referrals.findByInviteeUserId(AggregateReference.to(owner)).ifPresent(referral -> {
            referral.qualify(true, now);
            referrals.save(referral);
        });
    }
}
