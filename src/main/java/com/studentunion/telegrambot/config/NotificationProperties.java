package com.studentunion.telegrambot.config;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 业务通知与健康告警独立启用。
 * @param enabled 是否允许面向操作员的业务通知，默认关闭
 * @param broadcastChannelId 公开播报频道的负数标识，空表示不向频道播报，与操作员通知独立
 */
public record NotificationProperties(@DefaultValue("false") boolean enabled, @Nullable Long broadcastChannelId) {
    /** @throws IllegalArgumentException 频道配置指向用户私聊或无效标识 */
    public NotificationProperties {
        if (broadcastChannelId != null && broadcastChannelId >= 0) {
            throw new IllegalArgumentException("Telegram 播报频道须使用负数标识");
        }
    }
}
