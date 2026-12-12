package com.studentunion.telegrambot.handler;

import java.util.Set;

/**
 * 以独立 Spring Bean 注册管理用例。只实现所需路由，业务端口仍须校验操作权限、城市与资源归属。
 * 处理器通过 BotCardPresenter 在事务提交后发送卡片，按钮点击确认由分发器统一负责。
 */
public interface BotCommandHandler {
    /** 返回私聊命令名集合，推荐省略斜线，忽略大小写，cancel 为保留命令。 */
    default Set<String> commands() {
        return Set.of();
    }

    /** 返回本处理器可执行的服务端按钮动作名，区分大小写。 */
    default Set<String> callbackActions() {
        return Set.of();
    }

    /** 返回本处理器可恢复的对话步骤名，区分大小写。 */
    default Set<String> conversationSteps() {
        return Set.of();
    }

    /** 执行已匹配的私聊命令。声明命令却未实现时抛出 {@link UnsupportedOperationException}。 */
    default void handleCommand(BotCommandContext context) {
        throw new UnsupportedOperationException("未实现已注册的命令");
    }

    /** 执行已认领的按钮动作。声明动作却未实现时抛出 {@link UnsupportedOperationException}。 */
    default void handleCallback(BotCallbackContext context) {
        throw new UnsupportedOperationException("未实现已注册的按钮动作");
    }

    /** 处理当前步骤输入，显式保存下一步或清理对话。未实现已声明步骤时抛出 {@link UnsupportedOperationException}。 */
    default void handleConversation(BotConversationContext context) {
        throw new UnsupportedOperationException("未实现已注册的对话步骤");
    }
}
