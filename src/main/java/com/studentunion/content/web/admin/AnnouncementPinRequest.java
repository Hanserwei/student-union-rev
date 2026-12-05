package com.studentunion.content.web.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 仅调整公告排序。显式要求客户端提交位置和标记，避免漏传字段覆盖当前展示。
 *
 * @param pinned 管理员要求采用的公告置顶标记
 * @param pinOrder 调整后的非负排列序号，在相同置顶标记内按升序展示
 * @param expectedVersion 客户端读取稿件时的聚合版本，用于检测并发修改
 * @param cityCode 可选的归属核对条件，省略时由路径中的稿件标识定位
 */
record AnnouncementPinRequest(
        @NotNull Boolean pinned,
        @NotNull @PositiveOrZero Integer pinOrder,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Nullable String cityCode) {
}
