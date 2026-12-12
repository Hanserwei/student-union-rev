package com.studentunion.telegrambot.config;

import java.time.Duration;

import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 长轮询的等待时间和恢复位置。
 * @param botKey 投递、群消息和游标共用的稳定非敏感别名，默认 default，切换 Bot 时应更换
 * @param timeout 交给 Telegram 的整秒等待时间，默认 30 秒
 * @param limit 每批最多接收 1 至 100 条更新
 * @param retryDelay 分发或网络异常后重新读取游标前的等待时长，默认 5 秒
 */
public record PollingProperties(@DefaultValue("default") String botKey, @DefaultValue("30s") Duration timeout,
        @DefaultValue("100") int limit, @DefaultValue("5s") Duration retryDelay) {
    /** @throws IllegalArgumentException 别名为空、批量越界或无法进行有效等待 */
    public PollingProperties {
        if (botKey.isBlank() || timeout.toSeconds() < 1 || timeout.getNano() != 0
                || limit < 1 || limit > 100 || !retryDelay.isPositive()) {
            throw new IllegalArgumentException("Telegram 轮询参数无效");
        }
    }
}
