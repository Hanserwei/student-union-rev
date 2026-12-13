package com.studentunion.identity.api;

import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;

/**
 * 管理员专用的账号查询与治理端口。写入时传入本次认证的站内操作者和非空白审计原因（最多 500 字），
 * 版本冲突后须重新读取账号并确认操作。
 */
public interface IdentityOpsPort {

    /** 返回同一时刻的全站账号、角色、绑定及邀请统计。 */
    IdentityStatsSnapshot stats();

    /**
     * 保留原有分项查询签名。新调用使用 {@link #searchUsers(IdentityUserFilter, PageQuery)} 区分关键词和状态。
     *
     * @param query 匹配站内用户名、昵称、邀请码或 Telegram 编号的字面子串
     * @param status 账号状态 ACTIVE 或 SUSPENDED，忽略大小写，空白表示不限
     * @param role 账号须持有的站内角色
     * @param page 零基页码与页长
     * @return 按注册时间倒序排列的当前页及全部匹配账号数
     * @throws BusinessException 无法识别指定的账号状态
     */
    PageResult<IdentityUserBrief> searchUsers(@Nullable String query, @Nullable String status,
            @Nullable ActorRole role, PageQuery page);

    /**
     * 按组合条件检索账号，返回按注册时间倒序排列的当前页及全部匹配账号数。
     * @throws BusinessException 无法识别指定的账号状态
     */
    PageResult<IdentityUserBrief> searchUsers(IdentityUserFilter filter, PageQuery page);

    /**
     * 依照登录名唯一索引精确定位账号，包含已停用的会员。未命中时返回空，不回退到昵称等候选。
     * @param username 完整站内登录名，大小写由数据库按登录规则折叠
     * @return 唯一匹配的账号摘要
     */
    Optional<IdentityUserBrief> findByUsername(String username);

    /**
     * 按站内账号标识读取角色、分城、绑定状态及治理所需的版本和计数。
     * @throws ResourceNotFoundException 账号不存在
     */
    IdentityUserSnapshot userDetail(UUID userId);

    /**
     * 按已读版本停用账号并吊销其有效会话。
     * @return 实际保存的账号版本
     * @throws ForbiddenException 审计操作者与当前管理员不符
     * @throws BusinessException 审计原因空白或超过 500 字
     * @throws ConflictException 版本过时、账号已停用、试图停用自身或最后一名有效管理员
     * @throws ResourceNotFoundException 账号不存在
     */
    long suspend(UUID userId, long expectedVersion, String reason, CurrentUser actor);

    /**
     * 按已读版本恢复停用账号，原设备仍须重新登录。
     * @return 实际保存的账号版本
     * @throws ForbiddenException 审计操作者与当前管理员不符
     * @throws BusinessException 审计原因空白或超过 500 字
     * @throws ConflictException 版本过时或账号已启用
     * @throws ResourceNotFoundException 账号不存在
     */
    long activate(UUID userId, long expectedVersion, String reason, CurrentUser actor);

    /**
     * 吊销指定账号当前所有有效会话。
     * @return 实际吊销的会话数，没有有效会话时为零
     * @throws ForbiddenException 审计操作者与当前管理员不符
     * @throws BusinessException 审计原因空白或超过 500 字
     * @throws ConflictException 管理员试图吊销自身全部会话
     * @throws ResourceNotFoundException 账号不存在
     */
    int revokeSessions(UUID userId, String reason, CurrentUser actor);

    /**
     * 按已读版本解除 Telegram 绑定，保留已生效的邀请及奖励历史。
     * @throws ForbiddenException 审计操作者与当前管理员不符
     * @throws BusinessException 审计原因空白或超过 500 字
     * @throws ConflictException 解绑目标为操作者本人或账号版本已变化
     * @throws ResourceNotFoundException 账号不存在或尚未绑定 Telegram
     */
    void unbindTelegram(UUID userId, long expectedVersion, String reason, CurrentUser actor);
}
