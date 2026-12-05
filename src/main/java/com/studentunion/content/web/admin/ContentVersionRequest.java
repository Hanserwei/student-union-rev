package com.studentunion.content.web.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 稿件状态变更以其稳定标识定位；显式城市可进一步核对范围。
 *
 * @param expectedVersion 客户端读取稿件时的聚合版本，用于检测并发修改
 * @param cityCode 可选的归属核对条件，省略时由路径中的稿件标识定位
 */
record ContentVersionRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        @Nullable String cityCode) {
}
