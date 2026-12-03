package com.studentunion.identity.application.auth;

import com.studentunion.identity.application.profile.AccountSummary;

/** 仅供应用层与 Cookie 写出端交接。响应体单独选择 user，避免会话令牌序列化。 */
public record SignedIn(String sessionToken, AccountSummary user) {
    @Override
    public String toString() {
        return "SignedIn[redacted]";
    }
}
