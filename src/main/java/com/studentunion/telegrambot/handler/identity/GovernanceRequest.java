package com.studentunion.telegrambot.handler.identity;

import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityUserSnapshot;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.state.BotCallbackAction;

/**
 * 详情卡片选定的治理操作。各轮沿用原始账号和版本，操作者每次从分发上下文重新取得。
 * @param member 已核对的站内目标和展示用户名
 * @param operation 待确认的治理动作
 * @param expectedVersion 展示详情时的版本，按执行时有效设备吊销会话时为空
 */
record GovernanceRequest(MemberTarget member, GovernanceOperation operation, @Nullable Long expectedVersion) {
    GovernanceRequest {
        if (operation != GovernanceOperation.REVOKE_SESSIONS && (expectedVersion == null || expectedVersion < 0)) {
            throw new ConflictException("缺少有效的账号版本");
        }
    }

    static GovernanceRequest of(IdentityUserSnapshot user, GovernanceOperation operation) {
        var member = new MemberTarget(user.userId(), user.username());
        return new GovernanceRequest(member, operation,
                operation == GovernanceOperation.REVOKE_SESSIONS ? null : user.version());
    }

    static GovernanceRequest from(BotCallbackAction action, TelegramOperator operator) {
        return restore(action.payload(), action.expectedVersion(), operator);
    }

    static GovernanceRequest from(JsonNode conversation, TelegramOperator operator) {
        JsonNode version = conversation.path("expectedVersion");
        return restore(conversation,
                version.isIntegralNumber() && version.canConvertToLong() ? version.longValue() : null,
                operator);
    }

    /** 仅在最终确认时调用。版本过时交由处理器提示刷新，禁止改用新版本自动重试。 */
    String execute(IdentityOpsPort identity, String reason, CurrentUser actor) {
        UUID id = member.userId();
        String result = switch (operation) {
            case SUSPEND -> "已停用账号，版本 " + identity.suspend(id, version(), reason, actor);
            case ACTIVATE -> "已恢复账号，版本 " + identity.activate(id, version(), reason, actor);
            case REVOKE_SESSIONS -> "已吊销 " + identity.revokeSessions(id, reason, actor) + " 个有效会话";
            case UNBIND_TELEGRAM -> {
                identity.unbindTelegram(id, version(), reason, actor);
                yield "已解除 Telegram 绑定";
            }
        };
        return member.label() + "\n" + result;
    }

    ObjectNode payload() {
        return member.payload().put("operation", operation.name());
    }

    String summary() {
        String revision = expectedVersion == null ? "" : "\n账号版本 " + expectedVersion;
        return operation.label() + "\n" + member.label() + revision + "\n" + operation.impact();
    }

    /** 在提示、输入理由和最终确认时均核对本人限制，不能仅依赖详情卡片是否隐藏了按钮。 */
    private static GovernanceRequest restore(JsonNode data, @Nullable Long version, TelegramOperator operator) {
        MemberTarget target = MemberTarget.from(data);
        GovernanceOperation operation;
        try {
            operation = GovernanceOperation.valueOf(data.path("operation").stringValue(""));
        } catch (IllegalArgumentException invalid) {
            throw new ConflictException("会员操作已失效");
        }
        operation.requireAllowed(target.userId(), operator);
        return new GovernanceRequest(target, operation, version);
    }

    private long version() {
        return Objects.requireNonNull(expectedVersion, "版本化治理操作缺少账号版本");
    }
}
