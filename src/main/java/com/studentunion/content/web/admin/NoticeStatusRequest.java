package com.studentunion.content.web.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 运营确认通知启停及要修改的版本。 */
record NoticeStatusRequest(boolean enabled, @NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode) {
}
