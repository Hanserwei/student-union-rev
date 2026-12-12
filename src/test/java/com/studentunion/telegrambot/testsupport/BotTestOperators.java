package com.studentunion.telegrambot.testsupport;

import java.util.Set;
import java.util.UUID;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;

/** 为分发、审计和存储测试构造满足站内身份约束的操作员。 */
public final class BotTestOperators {
    private BotTestOperators() {
    }

    /** 每次生成独立站内账号，即便传入相同 Telegram 标识也可模拟重新绑定。 */
    public static TelegramOperator operator(long telegramId) {
        UUID id = UUID.randomUUID();
        var actor = new CurrentUser(id.toString(), Set.of(ActorRole.MEMBER, ActorRole.REVIEWER));
        return new TelegramOperator(id, "test_user", "测试操作员", actor, telegramId);
    }
}
