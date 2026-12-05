package com.studentunion.identity.application.auth;

import com.studentunion.identity.application.profile.AccountSummary;

/**
 * 仅供应用层与 Cookie 写出端交接。响应体单独选择 user，避免会话令牌序列化。
 *
 * @param sessionToken 写入 HttpOnly Cookie 的不透明会话令牌原文，仅在签发响应中使用
 * @param user 该会话已认证会员的站内资料摘要
 */
public record SignedIn(String sessionToken, AccountSummary user) {
    @Override
    public String toString() {
        return "SignedIn[redacted]";
    }
}
