package com.studentunion.identity.application.telegram;

import java.time.Instant;

/**
 * 包含规范化签名摘要与有效窗口，供唯一插入执行重放保护。
 *
 * @param profile 经过签名与时效校验的 Telegram 身份资料
 * @param payloadHash 已验证的 HMAC-SHA256 十六进制摘要，用于识别重复授权载荷
 * @param expiresAt 本次授权签发时间加有效窗口得到的 UTC 到期时间
 */
record VerifiedTelegram(
        TelegramProfile profile,
        String payloadHash,
        Instant expiresAt) {}
