package com.studentunion.telegrambot.notification.alert;

/**
 * 告警维度和异常状态摘要，禁止存放请求、密钥或异常原文。
 * @param key 稳定的监控项标识
 * @param fingerprint 当前故障指纹，同一故障在冷却期内仅通知一次
 */
public record BotAlert(String key, String fingerprint) {
}
