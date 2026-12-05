package com.studentunion.incentive.web.admin.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 运营状态操作必须回传客户端最后读取的版本。
 *
 * @param expectedVersion 客户端读取目标配置时取得的非负版本号，用于拒绝覆盖并发变更
 */
public record IncentiveVersionRequest(@NotNull @PositiveOrZero Long expectedVersion) {
    /** 整包修订与新建共用资料格式，修订时必须携带版本。 */
    public static long required(@Nullable Long version) {
        if (version == null) {
            throw new IllegalArgumentException("修订配置必须提供 expectedVersion");
        }
        return version;
    }
}
