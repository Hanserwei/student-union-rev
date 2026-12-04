package com.studentunion.content.web.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 仅调整公告排序。显式要求客户端提交位置和标记，避免漏传字段覆盖当前展示。 */
record AnnouncementPinRequest(@NotNull Boolean pinned, @NotNull @PositiveOrZero Integer pinOrder,
        @NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode) {
}
