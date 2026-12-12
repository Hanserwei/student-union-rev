package com.studentunion.telegrambot.state;

import tools.jackson.databind.JsonNode;

/**
 * 当前等待操作者补充输入的步骤。不保存私密凭据或原始 Telegram 更新。
 * @param stepType 处理器声明的步骤名，区分大小写
 * @param payload 恢复后续用例所需的最小 JSON 快照
 */
public record BotConversation(String stepType, JsonNode payload) {
    /** @throws IllegalArgumentException 步骤名为空白 */
    public BotConversation {
        if (stepType.isBlank()) {
            throw new IllegalArgumentException("对话步骤不能为空");
        }
    }
}
