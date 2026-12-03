package com.studentunion.identity.domain.account;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.ExternalUrl;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 会员的稳定身份、展示资料与邀请码。新账号的公开名称与登录凭据独立生成。 */
@Table("user_account")
public final class UserAccount extends AuditedAggregate {
    @Id private final UUID id;
    private final String username;
    private final String displayName;
    private final @Nullable String avatarUrl;
    private final String inviteCode;
    private final String status;
    @MappedCollection(idColumn = "user_id") private final Set<AccountRole> roles;

    UserAccount(UUID id, String username, String displayName, @Nullable String avatarUrl,
            String inviteCode, String status, Set<AccountRole> roles) {
        if (!username.matches("[\\p{L}\\p{N}_.-]{3,32}")) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "用户名须为 3 至 32 个字母、数字、点、下划线或连字符");
        }
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.avatarUrl = avatarUrl == null ? null : new ExternalUrl(avatarUrl).value();
        this.inviteCode = inviteCode;
        this.status = status;
        this.roles = Set.copyOf(roles);
    }

    /** 生成可公开的随机会员名及独立的邀请码，角色由注册事务统一授予。 */
    public static UserAccount register(String username) {
        String invite = UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
        return new UserAccount(UUID.randomUUID(), username, "会员" + UUID.randomUUID().toString().substring(0, 8),
                null, invite, "ACTIVE", Set.of(new AccountRole(ActorRole.MEMBER)));
    }

    /** 永久稳定的账号标识，用于会话主体和归属判断。 */
    public UUID id() {
        return id;
    }
}
