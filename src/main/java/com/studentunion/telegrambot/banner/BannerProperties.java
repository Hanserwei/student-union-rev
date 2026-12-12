package com.studentunion.telegrambot.banner;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 私聊头图独立于消息收发总开关，关闭后仍可使用完整键盘。
 * @param enabled 默认启用，关闭时跳过绘制和上传
 * @param fontPath 部署方挂载的 TTF 或 OTF 字体路径，空值或空白表示探测系统字体
 */
@ConfigurationProperties("app.telegram-bot.banner")
public record BannerProperties(@DefaultValue("true") boolean enabled, @Nullable String fontPath) {}
