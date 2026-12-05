package com.studentunion.content.web.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 运营确认通知启停及要修改的版本。
 *
 * @param enabled 目标启用标记，停用将退出公开展示，启用仍须满足时间窗
 * @param expectedVersion 客户端读取稿件时的聚合版本，用于检测并发修改
 * @param cityCode 可选的归属核对条件，省略时由路径中的稿件标识定位
 */
record NoticeStatusRequest(
        boolean enabled,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Nullable String cityCode) {
}
