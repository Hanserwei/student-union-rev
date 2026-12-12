package com.studentunion.telegrambot.config;

import java.time.Duration;

import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 交互状态到达截止时刻即不可使用。
 * @param callbackTtl 按钮自签发起的有效期，默认 15 分钟
 * @param conversationTtl 对话自最近一次保存起的有效期，默认 10 分钟
 */
public record InteractionProperties(@DefaultValue("15m") Duration callbackTtl,
        @DefaultValue("10m") Duration conversationTtl) {
    /** @throws IllegalArgumentException 任一有效期非正 */
    public InteractionProperties {
        if (!callbackTtl.isPositive() || !conversationTtl.isPositive()) {
            throw new IllegalArgumentException("Telegram 交互有效期必须为正");
        }
    }
}
