package com.studentunion.identity.domain.account;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.identity.ProfileAvatarUrl;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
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
    private AccountStatus status;
    @MappedCollection(idColumn = "user_id") private Set<AccountRole> roles;

    UserAccount(UUID id, String username, String displayName, @Nullable String avatarUrl,
            String inviteCode, AccountStatus status, Set<AccountRole> roles) {
        if (!username.matches("[\\p{L}\\p{N}_.-]{3,32}")) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "用户名须为 3 至 32 个字母、数字、点、下划线或连字符");
        }
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.avatarUrl = avatarUrl == null ? null : new ProfileAvatarUrl(avatarUrl).value();
        this.inviteCode = inviteCode;
        this.status = Objects.requireNonNull(status, "账号状态不能为空");
        this.roles = Set.copyOf(roles);
    }

    /** 生成可公开的随机会员名及独立的邀请码，角色由注册事务统一授予。 */
    public static UserAccount register(String username) {
        String invite = UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
        return new UserAccount(UUID.randomUUID(), username, "会员" + UUID.randomUUID().toString().substring(0, 8),
                null, invite, AccountStatus.ACTIVE, Set.of(new AccountRole(ActorRole.MEMBER)));
    }

    /** 永久稳定的账号标识，用于会话主体和归属判断。 */
    public UUID id() {
        return id;
    }

    /** 返回决定认证资格的当前状态。 */
    public AccountStatus status() {
        return status;
    }

    /** 返回不可变角色快照，隐藏 JDBC 从表的行表示。 */
    public Set<ActorRole> roles() {
        return roles.stream().map(AccountRole::role).collect(Collectors.toUnmodifiableSet());
    }

    /** 停用后拒绝签发及解析会话，重复停用抛出 {@link ConflictException}。 */
    public void suspend() {
        if (status != AccountStatus.ACTIVE) {
            throw new ConflictException("账号已经停用");
        }
        status = AccountStatus.SUSPENDED;
    }

    /** 恢复停用账号的登录资格，已生效的吊销记录继续有效。 */
    public void activate() {
        if (status != AccountStatus.SUSPENDED) {
            throw new ConflictException("账号已经启用");
        }
        status = AccountStatus.ACTIVE;
    }

    /**
     * 角色集合一次性完整替换，调用方不能通过修改原集合改变已授予的权限。
     * @throws BusinessException 角色集合为空或包含非账号角色
     */
    public void replaceRoles(Set<ActorRole> replacement) {
        Objects.requireNonNull(replacement, "账号角色集合不能为空");
        if (replacement.isEmpty() || replacement.stream().anyMatch(role -> role == null || role == ActorRole.GUEST)) {
            throw new BusinessException("账号必须至少持有一个有效的非游客角色");
        }
        roles = replacement.stream().map(AccountRole::new).collect(Collectors.toUnmodifiableSet());
    }
}
