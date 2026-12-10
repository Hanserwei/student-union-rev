package com.studentunion.identity.application.password;

import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.application.IdentityAudit;
import com.studentunion.identity.application.session.SessionService;
import com.studentunion.identity.domain.account.PasswordPolicy;
import com.studentunion.identity.domain.account.UserAccount;
import com.studentunion.identity.domain.account.UserAccountRepository;
import com.studentunion.identity.domain.account.UserCredential;
import com.studentunion.identity.domain.account.UserCredentialRepository;
import com.studentunion.identity.infrastructure.admin.AccountGovernanceStore;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;

/** 密码写入、设备吊销与账号版本在同一事务提交，按账号串行化登录和改密。 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class PasswordMaintenance {
    private final AccountGovernanceStore store;
    private final UserAccountRepository accounts;
    private final UserCredentialRepository credentials;
    private final PasswordEncoder passwords;
    private final SessionService sessions;
    private final AdminAuditRecorder audit;
    private final Clock clock;

    PasswordMaintenance(AccountGovernanceStore store, UserAccountRepository accounts,
            UserCredentialRepository credentials,
            PasswordEncoder passwords, SessionService sessions, AdminAuditRecorder audit, Clock clock) {
        this.store = store;
        this.accounts = accounts;
        this.credentials = credentials;
        this.passwords = passwords;
        this.sessions = sessions;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * 校验本人旧密码，保留当前设备。推进账号版本使改密前打开的管理端重置表单失效。
     * @throws BusinessException 旧密码不匹配、新密码复用、两次输入不一致或强度不足
     */
    public void change(UUID id, String currentToken, String currentPassword, String newPassword, String confirmation) {
        UserAccount account = lockAccount(id);
        UserCredential credential = credential(id);
        if (!PasswordPolicy.fitsBcrypt(currentPassword)
                || !passwords.matches(currentPassword, credential.passwordHash())) {
            throw new BusinessException("当前密码不正确");
        }
        PasswordPolicy.requireStrong(newPassword);
        // 以编码器的口令等价性判定复用，覆盖 UTF-8 编码时等价的输入。
        if (!newPassword.equals(confirmation) || passwords.matches(newPassword, credential.passwordHash())) {
            throw new BusinessException("新密码须与确认密码一致且与旧密码不同");
        }
        sessions.revokeOtherDevices(id, currentToken);
        replace(credential, newPassword);
        accounts.save(account);
    }

    /**
     * 根据管理员最后读到的账号版本强制换密并返回实际吊销设备数。
     * @throws ConflictException 操作针对管理员本人或版本已经变化
     * @throws ResourceNotFoundException 目标账号或凭据不存在
     * @throws BusinessException 新密码未满足强度要求
     */
    public int reset(UUID id, String newPassword, long expectedVersion, String reason, CurrentUser actor) {
        if (id.toString().equals(actor.principalId())) {
            throw new ConflictException("请通过本人改密接口修改密码");
        }
        PasswordPolicy.requireStrong(newPassword);
        UserAccount account = lockAccount(id);
        AggregateVersions.require(account, expectedVersion);
        replace(credential(id), newPassword);
        UserAccount saved = accounts.save(account);
        int revoked = store.revokeSessions(id, clock.instant());
        // 即使操作者将新密码误贴到原因中，也不把它写入永久审计。
        String safeReason = reason.contains(newPassword) ? "已隐去含密码的操作原因" : reason;
        audit.record(actor, IdentityAudit.USER_PASSWORD_RESET, id.toString(), null, safeReason,
                Map.of("version", Objects.requireNonNull(saved.version()), "revokedSessionCount", revoked));
        return revoked;
    }

    private UserAccount lockAccount(UUID id) {
        store.lockAccount(id);
        return accounts.findById(id).orElseThrow(() -> new ResourceNotFoundException("账号不存在"));
    }

    private UserCredential credential(UUID id) {
        return credentials.findById(id).orElseThrow(() -> new ResourceNotFoundException("账号凭据不存在"));
    }

    private void replace(UserCredential credential, String newPassword) {
        credential.replace(passwords.encode(newPassword), clock.instant());
        credentials.save(credential);
    }
}
