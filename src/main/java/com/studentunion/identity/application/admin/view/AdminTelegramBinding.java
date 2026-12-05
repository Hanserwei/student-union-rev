package com.studentunion.identity.application.admin.view;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * 已验签的 Telegram 绑定摘要，未绑定时身份字段均为空。
 *
 * @param bound 该站内账号当前是否存在 Telegram 绑定
 * @param externalUserId 绑定对应的 Telegram 用户编号，未绑定时为空
 * @param username Telegram 授权数据中的用户名，未绑定或对方未设置时为空
 * @param displayName Telegram 授权数据中的展示名，未绑定时为空
 * @param verifiedAt 服务端保存的 Telegram 身份核验时间（UTC），未绑定时为空
 */
public record AdminTelegramBinding(
        boolean bound,
        @Nullable String externalUserId,
        @Nullable String username,
        @Nullable String displayName,
        @Nullable Instant verifiedAt) {}
