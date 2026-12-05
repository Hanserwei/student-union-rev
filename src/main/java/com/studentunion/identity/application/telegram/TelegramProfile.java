package com.studentunion.identity.application.telegram;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * 经签名校验的外部资料。authDate 是供应商的秒级签发时间，供更新照片时比较新旧。
 *
 * @param externalUserId 验签通过的 Telegram 用户编号，作为第三方身份唯一键
 * @param username Telegram 用户名，授权数据未提供时为空
 * @param displayName 从 Telegram 签名资料取得的显示名称
 * @param avatarUrl 授权资料中的 HTTPS 头像地址，未随授权提供时为空
 * @param authDate Telegram 签发此次授权的 UTC 时间，来源为 auth_date 的纪元秒
 */
public record TelegramProfile(
        String externalUserId,
        @Nullable String username,
        String displayName,
        @Nullable String avatarUrl,
        Instant authDate) {}
