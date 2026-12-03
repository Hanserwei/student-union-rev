/**
 * 账号与会话限界上下文，负责服务端身份验证、Telegram 绑定、收藏及邀请。
 * 仅依赖 shared，通过公开的身份契约供获准依赖的业务模块使用。
 */
@org.jspecify.annotations.NullMarked
@org.springframework.modulith.ApplicationModule(displayName = "Identity and sessions",
        allowedDependencies = {"shared"})
package com.studentunion.identity;
