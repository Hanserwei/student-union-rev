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
    private String passwordHash;
    private Instant passwordUpdatedAt;

    /** 将编码器产物关联到唯一账号并记录最后变更时间。 */
    public UserCredential(UUID userId, String passwordHash, Instant passwordUpdatedAt) {
        this.userId = userId;
        this.passwordHash = passwordHash;
        this.passwordUpdatedAt = passwordUpdatedAt;
    }

    /** 只供身份应用层比对口令，摘要与原文均不得写入响应和审计。 */
    public String passwordHash() {
        return passwordHash;
    }

    /** 用新编码的口令及其生效时间覆盖旧凭据，仓储保存时同步推进版本。 */
    public void replace(String encodedPassword, Instant at) {
        passwordHash = encodedPassword;
        passwordUpdatedAt = at;
    }
}
