package com.studentunion.identity.application.profile;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.domain.account.DisplayNamePolicy;
import com.studentunion.shared.domain.ExternalUrl;
import com.studentunion.shared.error.ConflictException;

/** 本人资料变更按账号根行与停用、解绑、头像上传串行，保留稳定的账号标识与会话。 */
@Service
public class ProfileMaintenance {
    private final JdbcClient jdbc;
    private final Clock clock;

    ProfileMaintenance(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** 修改有效会员的公开署名。按账号标识更新，不触及登录名、其他会员或已签发会话。 */
    @Transactional
    public void changeDisplayName(UUID owner, String displayName) {
        String name = DisplayNamePolicy.requireValid(displayName);
        int changed = jdbc.sql("""
                UPDATE user_account SET display_name=?, version=version+1, modified_at=?, modified_by=?
                WHERE id=? AND status='ACTIVE'
                """).params(name, Timestamp.from(clock.instant()), owner.toString(), owner).update();
        if (changed == 0) {
            throw new ConflictException("账号当前不能修改昵称");
        }
    }

    /** 采用当前归属的签名资料快照；无照片时保留旧头像，成功切换时同步移除自己的已上传图片。 */
    @Transactional
    public void useTelegramAvatar(UUID owner) {
        // 先锁账号再读取当前绑定，避免同步读到已被治理端移除的外部身份。
        jdbc.sql("SELECT id FROM user_account WHERE id=? AND status='ACTIVE' FOR UPDATE").param(owner)
                .query(UUID.class).optional().orElseThrow(() -> new ConflictException("账号当前不能更新头像"));
        String photo = jdbc.sql("""
                SELECT external_avatar_url FROM external_identity
                WHERE user_id=? AND provider='TELEGRAM' AND external_avatar_url IS NOT NULL
                """).param(owner).query(String.class).optional()
                .orElseThrow(() -> new ConflictException("当前绑定暂无可同步的 Telegram 头像"));
        try {
            new ExternalUrl(photo);
        } catch (IllegalArgumentException invalid) {
            throw new ConflictException("当前绑定的 Telegram 头像地址无效");
        }
        jdbc.sql("""
                UPDATE user_account SET avatar_url=?, version=version+1, modified_at=?, modified_by=?
                WHERE id=?
                """).params(photo, Timestamp.from(clock.instant()), owner.toString(), owner).update();
        jdbc.sql("DELETE FROM user_avatar_image WHERE user_id=?").param(owner).update();
    }
}
