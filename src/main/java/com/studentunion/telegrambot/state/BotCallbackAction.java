package com.studentunion.telegrambot.state;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * 只在服务端保留的按钮参数。处理器仍须按最新授权校验目标并将版本和幂等键传给业务用例。
 * @param actionType 区分大小写的处理器动作名
 * @param payload 业务字段的 JSON 快照，不含凭据
 * @param expectedVersion 按钮签发时读到的非负资源版本，只读动作可为空
 * @param idempotencyKey 全局唯一业务键，无幂等要求时为空
 */
public record BotCallbackAction(String actionType, JsonNode payload, @Nullable Long expectedVersion,
        @Nullable String idempotencyKey) {
    /** @throws IllegalArgumentException 动作或幂等键为空白，或版本为负 */
    public BotCallbackAction {
        if (actionType.isBlank() || (expectedVersion != null && expectedVersion < 0)
                || (idempotencyKey != null && idempotencyKey.isBlank())) {
            throw new IllegalArgumentException("回调动作、版本或幂等键无效");
        }
    }
}
