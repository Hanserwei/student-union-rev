package com.studentunion.identity.application.admin;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityStatsSnapshot;
import com.studentunion.identity.api.IdentityUserBrief;
import com.studentunion.identity.api.IdentityUserFilter;
import com.studentunion.identity.api.IdentityUserSnapshot;
import com.studentunion.identity.application.admin.view.AdminTelegramBinding;
import com.studentunion.identity.application.admin.view.AdminUserDetail;
import com.studentunion.identity.application.admin.view.AdminUserStats;
import com.studentunion.identity.application.admin.view.AdminUserSummary;
import com.studentunion.identity.domain.account.AccountStatus;
import com.studentunion.identity.infrastructure.admin.AdminIdentityReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.OperationReason;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.security.CurrentUserResolver;

/** 外部适配层不经过管理端路由，在端口校验管理员权限。事务、锁和审计仍由治理服务统一处理。 */
@Service
@PreAuthorize("hasRole(T(com.studentunion.shared.domain.ActorRole).ADMIN.roleName())")
class IdentityOpsAdapter implements IdentityOpsPort {
    private final AdminIdentityReader reader;
    private final IdentityGovernanceService governance;
    private final CurrentUserResolver actors;

    IdentityOpsAdapter(AdminIdentityReader reader, IdentityGovernanceService governance, CurrentUserResolver actors) {
        this.reader = reader;
        this.governance = governance;
        this.actors = actors;
    }

    /** 保留读模型分别聚合账号、角色及邀请的统计口径。 */
    @Override
    public IdentityStatsSnapshot stats() {
        AdminUserStats stats = reader.stats();
        return new IdentityStatsSnapshot(
                stats.totalUsers(),
                stats.activeUsers(),
                stats.suspendedUsers(),
                stats.telegramBoundUsers(),
                stats.reviewerCount(),
                stats.adminCount(),
                stats.newUsersLast24h(),
                stats.qualifiedReferrals(),
                stats.pendingReferrals());
    }

    /** 两个签名都在适配器上实现，确保分项查询也经过本类的管理员方法授权。 */
    @Override
    public PageResult<IdentityUserBrief> searchUsers(@Nullable String query, @Nullable String status,
            @Nullable ActorRole role, PageQuery page) {
        return searchUsers(new IdentityUserFilter(query, status, role), page);
    }

    /** 不附加绑定或分城限制，保留读模型的分页条件、匹配总数和条目顺序。 */
    @Override
    public PageResult<IdentityUserBrief> searchUsers(IdentityUserFilter filter, PageQuery page) {
        PageResult<AdminUserSummary> users = reader.users(filter.query(), accountStatus(filter.status()),
                filter.role(), null, null, page);
        List<IdentityUserBrief> items = users.items().stream().map(IdentityOpsAdapter::brief).toList();
        return new PageResult<>(items, users.query(), users.totalElements());
    }

    /** {@inheritDoc} */
    @Override
    public Optional<IdentityUserBrief> findByUsername(String username) {
        return reader.findByUsername(username).map(IdentityOpsAdapter::brief);
    }

    /** Telegram 摘要只保留绑定状态及核验时间，避免外部标识和联系方式进入交互消息。 */
    @Override
    public IdentityUserSnapshot userDetail(UUID userId) {
        AdminUserDetail user = reader.detail(userId);
        AdminTelegramBinding telegram = user.telegram();
        return new IdentityUserSnapshot(
                user.userId(),
                user.username(),
                user.displayName(),
                user.status().name(),
                user.roles(),
                user.grantedReviewCities(),

                telegram.bound(),
                telegram.verifiedAt(),

                user.activeSessionCount(),
                user.qualifiedReferralCount(),
                user.favoriteCount(),
                user.version());
    }

    /** 由治理服务在同一事务内停用账号并吊销会话，返回实际保存的版本。 */
    @Override
    public long suspend(UUID userId, long expectedVersion, String reason, CurrentUser actor) {
        requireAudit(actor, reason);
        return governance.suspend(userId, expectedVersion, reason, actor);
    }

    /** 恢复账号后返回治理服务保存的版本，历史会话保持吊销。 */
    @Override
    public long activate(UUID userId, long expectedVersion, String reason, CurrentUser actor) {
        requireAudit(actor, reason);
        return governance.activate(userId, expectedVersion, reason, actor);
    }

    /** 返回治理服务在持有账号锁时实际吊销的会话数。 */
    @Override
    public int revokeSessions(UUID userId, String reason, CurrentUser actor) {
        requireAudit(actor, reason);
        return governance.revokeSessions(userId, reason, actor);
    }

    /** 以操作者确认的账号版本解绑，版本冲突或绑定缺失时原样传递异常。 */
    @Override
    public void unbindTelegram(UUID userId, long expectedVersion, String reason, CurrentUser actor) {
        requireAudit(actor, reason);
        governance.unbindTelegram(userId, expectedVersion, reason, actor);
    }

    /** 端口绕过 MVC 校验，治理服务还依赖操作者身份判断是否在操作本人，必须先核对当前主体。 */
    private void requireAudit(CurrentUser actor, String reason) {
        if (!actor.equals(actors.resolve())) {
            throw new ForbiddenException("治理操作者与当前管理员不符");
        }
        if (!OperationReason.valid(reason)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "治理原因须为 1 至 500 个字符且不能全为空白");
        }
    }

    private static @Nullable AccountStatus accountStatus(@Nullable String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return AccountStatus.valueOf(status.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "账号状态无效");
        }
    }

    private static IdentityUserBrief brief(AdminUserSummary user) {
        return new IdentityUserBrief(
                user.userId(),
                user.username(),
                user.displayName(),
                user.status().name(),
                user.roles(),
                user.telegramBound(),
                user.version());
    }
}
