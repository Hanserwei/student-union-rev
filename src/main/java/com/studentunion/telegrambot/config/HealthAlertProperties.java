package com.studentunion.telegrambot.config;

import java.time.Duration;

import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 健康检查及同一指纹的通知频率。
 * @param enabled 是否启用健康告警，默认关闭
 * @param checkInterval 健康检查间隔，默认一分钟
 * @param cooldown 相同未恢复告警再次通知的最短间隔，默认 30 分钟
 */
public record HealthAlertProperties(@DefaultValue("false") boolean enabled,
        @DefaultValue("1m") Duration checkInterval, @DefaultValue("30m") Duration cooldown) {
    /** @throws IllegalArgumentException 检查或冷却间隔非正 */
    public HealthAlertProperties {
        if (!checkInterval.isPositive() || !cooldown.isPositive()) {
            throw new IllegalArgumentException("健康检查和告警冷却间隔必须为正");
        }
    }
}
