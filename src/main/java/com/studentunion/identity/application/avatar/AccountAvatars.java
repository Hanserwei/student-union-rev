package com.studentunion.identity.application.avatar;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.ProfileAvatarUrl;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 原子替换本人的公开头像；图片 ID 每次更新，公开地址与账号 ID 独立。 */
@Service
public class AccountAvatars {
    private final JdbcClient jdbc;
    private final Clock clock;

    AccountAvatars(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** 调用方须先净化图片。与绑定资料同步和账号治理共用账号行锁，失败时保留旧图与原地址。 */
    @Transactional
    public void replace(UUID owner, byte[] png) {
        UUID imageId = UUID.randomUUID();
        int changed = jdbc.sql("""
                UPDATE user_account SET avatar_url=?,version=version+1,modified_at=?,modified_by=?
                WHERE id=? AND status='ACTIVE'
                """).params(ProfileAvatarUrl.uploaded(imageId).value(), Timestamp.from(clock.instant()), owner.toString(), owner)
                .update();
        if (changed == 0) {
            throw new ConflictException("账号当前不能修改头像");
        }
        jdbc.sql("""
                INSERT INTO user_avatar_image(user_id,image_id,png) VALUES (?,?,?)
                ON CONFLICT (user_id) DO UPDATE SET image_id=EXCLUDED.image_id,png=EXCLUDED.png
                """).params(owner, imageId, png).update();
    }

    /** 只公开仍为有效账号当前头像的 PNG；更换来源或停用账号后原链接立即返回 404。 */
    @Transactional(readOnly = true)
    public byte[] currentImage(UUID imageId) {
        return jdbc.sql("""
                SELECT img.png FROM user_avatar_image img JOIN user_account a ON a.id=img.user_id
                WHERE img.image_id=? AND a.status='ACTIVE' AND a.avatar_url=?
                """).params(imageId, ProfileAvatarUrl.uploaded(imageId).value())
                .query((rs, row) -> rs.getBytes("png")).optional()
                .orElseThrow(() -> new ResourceNotFoundException("头像不存在"));
    }
}
