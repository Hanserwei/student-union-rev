package com.studentunion.telegrambot.state;

import java.util.Optional;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.error.ConflictException;

/** 按钮只携带随机短令牌。签发和消费均绑定站内账号与 Telegram 用户。 */
public interface BotCallbackRepository {
    /** Bot 模块内部按钮的协议前缀。 */
    String PREFIX = "cb:";

    /**
     * 持久化参数并返回可以直接写入 callback_data 的完整字符串，含协议前缀。
     * @throws ConflictException 非空幂等键已被签发，禁止用同一键覆盖原动作
     */
    String issue(TelegramOperator operator, BotCallbackAction action);

    /** 按不含前缀的令牌原子认领。白名单导航可重复读取，其他动作只可认领一次。过期、已使用、不存在或归属不符均返回空，越权尝试不消耗令牌。 */
    Optional<BotCallbackAction> consume(TelegramOperator operator, String tokenId);
}
