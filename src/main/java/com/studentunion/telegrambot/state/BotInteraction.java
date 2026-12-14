package com.studentunion.telegrambot.state;

import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.client.TelegramUpdate;

/** 对同一用户串行处理私聊步骤，重复更新不会再次执行写操作。 */
@FunctionalInterface
public interface BotInteraction {
    /**
     * 普通写入与更新收据原子提交，临时存储故障回滚后允许原更新重投。确定拒绝另记收据并结束原步骤。
     * 事件重投与物理清理先登记执行中，后续中断须人工核对。提交后回复失败不会撤销写入。
     * @return 交由入口回复的提示，空值表示处理器已安排回复
     * @throws RuntimeException 身份失效、业务拒绝、存储或出站失败，已有收据的更新不会再次执行业务
     */
    @Nullable
    String handle(TelegramOperator operator, TelegramUpdate update, Supplier<@Nullable String> action);
}
