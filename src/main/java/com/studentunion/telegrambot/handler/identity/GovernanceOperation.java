package com.studentunion.telegrambot.handler.identity;

import java.util.UUID;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.api.IdentityUserSnapshot;
import com.studentunion.shared.error.ConflictException;

/** Bot 允许的账号治理动作。卡片和执行入口共用本人保护条件，避免锁死管理员的登录入口。 */
enum GovernanceOperation {
    /** 停用与吊销有效会话由身份模块在同一事务提交。 */
    SUSPEND("停用账号", "同时吊销该账号的全部有效会话。"),
    /** 恢复不会重新启用旧会话。 */
    ACTIVATE("恢复账号", "账号恢复后，原设备仍需重新登录。"),
    /** 以执行时有效的设备为准，不受账号版本约束。 */
    REVOKE_SESSIONS("吊销全部会话", "该账号的所有设备都需重新登录。"),
    /** 解除绑定后，该会员将无法通过原 Telegram 身份操作 Bot。 */
    UNBIND_TELEGRAM("风控解绑 Telegram", "将解除该账号的 Telegram 绑定。");

    private final String label;
    private final String impact;

    GovernanceOperation(String label, String impact) {
        this.label = label;
        this.impact = impact;
    }

    /** 只为当前状态下有意义的操作签发按钮。 */
    boolean available(IdentityUserSnapshot user, TelegramOperator operator) {
        return !blocksSelf(user.userId(), operator) && switch (this) {
            case SUSPEND, REVOKE_SESSIONS -> "ACTIVE".equals(user.status());
            case ACTIVATE -> "SUSPENDED".equals(user.status());
            case UNBIND_TELEGRAM -> user.telegramBound();
        };
    }

    /** @throws ConflictException 历史按钮或对话的目标是当前管理员本人且操作可能切断其访问 */
    void requireAllowed(UUID userId, TelegramOperator operator) {
        if (blocksSelf(userId, operator)) {
            throw new ConflictException("不能对自己的账号执行「" + label + "」");
        }
    }

    String label() {
        return label;
    }

    String impact() {
        return impact;
    }

    private boolean blocksSelf(UUID userId, TelegramOperator operator) {
        return this != ACTIVATE && operator.userId().equals(userId);
    }
}
