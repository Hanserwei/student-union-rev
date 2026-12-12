package com.studentunion.telegrambot.config;

import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 业务通知与健康告警独立启用。
 * @param enabled 是否允许面向操作员的业务通知，默认关闭
 */
public record NotificationProperties(@DefaultValue("false") boolean enabled) {
}
