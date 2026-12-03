package com.studentunion.identity.domain.account;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.jdbc.AuditedAggregate;

/** 与可展示账号资料独立的密码凭据。只接受 PasswordEncoder 产生的编码串。 */
@Table("user_credential")
public final class UserCredential extends AuditedAggregate {
    @Id private final UUID userId;
    private final String passwordHash;
    private final Instant passwordUpdatedAt;

    /** 将编码器产物关联到唯一账号并记录最后变更时间。 */
    public UserCredential(UUID userId, String passwordHash, Instant passwordUpdatedAt) {
        this.userId = userId;
        this.passwordHash = passwordHash;
        this.passwordUpdatedAt = passwordUpdatedAt;
    }
}
