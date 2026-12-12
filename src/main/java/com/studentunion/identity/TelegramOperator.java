package com.studentunion.identity;

import java.util.UUID;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;

/**
 * 一次 Telegram 更新对应的站内操作员快照，不可跨更新缓存或替代资源级授权。
 * @param userId 站内账号 UUID，也是审计主体标识
 * @param username 站内登录名，不采用 Telegram 用户名
 * @param displayName 站内展示名称
 * @param actor 站内账号及其全部当前角色，至少具有管理或审核权限
 * @param telegramUserId 已验证绑定的 Telegram 用户正整数标识
 */
public record TelegramOperator(UUID userId, String username, String displayName, CurrentUser actor,
        long telegramUserId) {
    /** @throws IllegalArgumentException 绑定标识、站内主体或操作员角色不匹配 */
    public TelegramOperator {
        if (telegramUserId <= 0 || !userId.toString().equals(actor.principalId())
                || !actor.hasAnyRole(ActorRole.ADMIN, ActorRole.REVIEWER)) {
            throw new IllegalArgumentException("操作员身份与绑定或角色不符");
        }
    }
}
