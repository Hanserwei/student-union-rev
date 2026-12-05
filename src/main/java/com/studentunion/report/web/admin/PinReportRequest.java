package com.studentunion.report.web.admin;

import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 缺少 pinned 应返回参数错误，避免隐式 false 撤销置顶。
 *
 * @param pinned 本次请求要求写入的置顶标记，仅对合规且公开的报告生效
 * @param expectedVersion 客户端读取报告时的非负聚合版本，用于乐观锁校验
 * @param cityCode 可选的报告归属城市校验，省略时按路径中的报告标识定位
 */
record PinReportRequest(
        @NotNull Boolean pinned,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Nullable String cityCode) {
}
