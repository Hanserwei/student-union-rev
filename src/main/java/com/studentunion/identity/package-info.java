/**
 * 账号与会话限界上下文，负责服务端身份验证、Telegram 绑定、收藏及邀请。
 * 收藏仅访问 catalog 根包的已发布档案只读契约。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Identity and sessions",
        allowedDependencies = {"shared", "catalog"})
package com.studentunion.identity;
