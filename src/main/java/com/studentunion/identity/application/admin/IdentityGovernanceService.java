package com.studentunion.identity.application.admin;

import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.application.IdentityAudit;
import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.identity.domain.account.UserAccount;
import com.studentunion.identity.domain.account.UserAccountRepository;
import com.studentunion.identity.infrastructure.admin.AccountGovernanceStore;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.security.ReviewCityDirectory;

/** 串行化会员治理写入，将会话吊销、角色与分城维护、审计和聚合版本放在同一提交边界。 */
@Service
// 获取治理锁后，管理员计数须使用新语句快照，才能看到等待期间另一治理事务的提交。
@Transactional(isolation = Isolation.READ_COMMITTED)
public class IdentityGovernanceService {
    private final UserAccountRepository accounts;
    private final AccountGovernanceStore store;
    private final ReviewCityDirectory directory;
    private final AdminAuditRecorder audit;
    private final Clock clock;

    IdentityGovernanceService(UserAccountRepository accounts, AccountGovernanceStore store,
            ReviewCityDirectory directory, AdminAuditRecorder audit, Clock clock) {
        this.accounts = accounts;
        this.store = store;
        this.directory = directory;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * 停用并吊销所有当前有效设备。
     * @return 停用后实际保存的账号版本
     * @throws ConflictException 操作为自锁、会导致失去最后管理员、版本过时或已经停用
     */
    public long suspend(UUID id, long expectedVersion, String reason, CurrentUser actor) {
        rejectSelf(id, actor);
        store.lockAdministratorGovernance();
        UserAccount account = locked(id, expectedVersion);
        if (account.status() == AccountStatus.ACTIVE && account.roles().contains(ActorRole.ADMIN)) {
            store.requireOtherActiveAdmin(id);
        }
        account.suspend();
        UserAccount saved = accounts.save(account);
        int revoked = store.revokeSessions(id, clock.instant());
        record(actor, IdentityAudit.USER_SUSPENDED, id, reason,
                Map.of("accountStatus", account.status().name(), "revokedSessionCount", revoked));
        return Objects.requireNonNull(saved.version());
    }

    /**
     * 只恢复停用账号，历史会话吊销继续生效。
     * @return 恢复后实际保存的账号版本
     * @throws ConflictException 版本过时或账号已经启用
     */
    public long activate(UUID id, long expectedVersion, String reason, CurrentUser actor) {
        UserAccount account = locked(id, expectedVersion);
        account.activate();
        UserAccount saved = accounts.save(account);
        record(actor, IdentityAudit.USER_ACTIVATED, id, reason, Map.of("accountStatus", account.status().name()));
        return Objects.requireNonNull(saved.version());
    }

    /**
     * 登出其他账号所有有效设备，返回实际吊销数。
     * @throws ConflictException 当前管理员试图登出自己的全部设备
     */
    public int revokeSessions(UUID id, String reason, CurrentUser actor) {
        rejectSelf(id, actor);
        store.lockAccount(id);
        int count = store.revokeSessions(id, clock.instant());
        record(actor, IdentityAudit.USER_SESSIONS_REVOKED, id, reason, Map.of("revokedSessionCount", count));
        return count;
    }

    /**
     * 原子替换角色，同时撤销已失去审核资格的动态授权。
     * @throws ConflictException 版本过时、自我降权或试图移除最后一名有效管理员
     * @throws BusinessException 角色集为空或包含游客
     */
    public void replaceRoles(UUID id, Set<ActorRole> roles, long expectedVersion, String reason, CurrentUser actor) {
        if (!roles.contains(ActorRole.ADMIN)) {
            rejectSelf(id, actor);
        }
        // 新授予的管理员也须与冷启动引导串行，避免空库检查与人工授权各自创建管理员。
        store.lockAdministratorGovernance();
        UserAccount account = locked(id, expectedVersion);
        if (account.status() == AccountStatus.ACTIVE && account.roles().contains(ActorRole.ADMIN)
                && !roles.contains(ActorRole.ADMIN)) {
            store.requireOtherActiveAdmin(id);
        }
        account.replaceRoles(roles);
        accounts.save(account);
        if (!roles.contains(ActorRole.REVIEWER)) {
            // 降权时一并删除分城，防止后续恢复 REVIEWER 时旧授权静默复活。
            store.replaceCities(id, Set.of(), actorId(actor), clock.instant());
        }
        record(actor, IdentityAudit.USER_ROLES_REPLACED, id, reason, Map.of("roles", account.roles()));
    }

    /**
     * 全量指定启用城市。清空授权也只允许对有效审核员执行。
     * @throws ConflictException 账号停用或缺少审核员角色
     * @throws BusinessException 请求包含未启用的城市
     */
    public void replaceCities(UUID id, Set<CityCode> cities, String reason, CurrentUser actor) {
        UserAccount account = locked(id);
        if (account.status() != AccountStatus.ACTIVE || !account.roles().contains(ActorRole.REVIEWER)) {
            throw new ConflictException("只能为有效审核员分配城市");
        }
        requireEnabledCities(cities);
        store.replaceCities(id, cities, actorId(actor), clock.instant());
        record(actor, IdentityAudit.REVIEW_CITIES_REPLACED, id, reason,
                Map.of("grantedCities", cities.stream().map(CityCode::value).sorted().toList()));
    }

    /**
     * 批量授权在首项写入前核对公共分城，单条用例在持有账号锁后再次核对最新目录。
     * @throws BusinessException 目录中缺少请求的启用城市
     */
    @Transactional(readOnly = true)
    public void requireEnabledCities(Set<CityCode> cities) {
        if (!directory.enabledCities().containsAll(cities)) {
            throw new BusinessException("授权城市必须存在且已启用");
        }
    }

    /**
     * 风控解绑只删除外部身份，保留邀请及发奖历史。
     * @throws ConflictException 管理员尝试解绑自身或账号版本已经变化
     * @throws ResourceNotFoundException 账号不存在或尚未绑定 Telegram
     */
    public void unbindTelegram(UUID id, long expectedVersion, String reason, CurrentUser actor) {
        rejectSelf(id, actor);
        UserAccount account = locked(id, expectedVersion);
        store.unbindTelegram(id);
        accounts.save(account);
        record(actor, IdentityAudit.TELEGRAM_UNBOUND, id, reason, Map.of("provider", "TELEGRAM"));
    }

    private UserAccount locked(UUID id, long version) {
        UserAccount account = locked(id);
        AggregateVersions.require(account, version);
        return account;
    }

    private UserAccount locked(UUID id) {
        store.lockAccount(id);
        return accounts.findById(id).orElseThrow(() -> new ResourceNotFoundException("账号不存在"));
    }

    private static UUID actorId(CurrentUser actor) {
        return UUID.fromString(Objects.requireNonNull(actor.principalId()));
    }

    private static void rejectSelf(UUID id, CurrentUser actor) {
        if (id.equals(actorId(actor))) {
            throw new ConflictException("管理员不能通过此操作锁定自身");
        }
    }

    private void record(CurrentUser actor, AuditAction action, UUID id, String reason, Map<String, ?> detail) {
        audit.record(actor, action, id.toString(), null, reason, detail);
    }
}
