package com.studentunion.shared.jdbc;

import java.util.UUID;

/** 后台任务只能在当前执行范围声明审计归属，不复制请求线程的安全上下文或赋予管理员权限。 */
public final class BackgroundAuditor {
    private static final ScopedValue<UUID> SUBMITTER = ScopedValue.newInstance();

    private BackgroundAuditor() {}

    /** 在持久化任务的动态作用域内使用提交人的 UUID，异常退出时也会恢复原审计人。 */
    public static void run(UUID submitter, Runnable work) {
        ScopedValue.where(SUBMITTER, submitter).run(work);
    }

    static String currentOr(String fallback) {
        return SUBMITTER.isBound() ? SUBMITTER.get().toString() : fallback;
    }
}
