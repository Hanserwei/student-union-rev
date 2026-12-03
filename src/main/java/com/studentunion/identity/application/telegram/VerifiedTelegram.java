package com.studentunion.identity.application.telegram;

import java.time.Instant;

/** 包含规范化签名摘要与有效窗口，供唯一插入执行重放保护。 */
record VerifiedTelegram(TelegramProfile profile, String payloadHash, Instant authDate, Instant expiresAt) {}
