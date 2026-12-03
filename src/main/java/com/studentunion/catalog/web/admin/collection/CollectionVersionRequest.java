package com.studentunion.catalog.web.admin.collection;

import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** 对全站唯一专区标识执行发布变更时必须提供已读版本。 */
record CollectionVersionRequest(@NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode) {
}
