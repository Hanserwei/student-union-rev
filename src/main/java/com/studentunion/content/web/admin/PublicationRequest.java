package com.studentunion.content.web.admin;

import java.time.Instant;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/** 计划生效时间为空时由服务端 UTC 时钟决定。 */
record PublicationRequest(@NotNull @PositiveOrZero Long expectedVersion, @Nullable String cityCode,
        @Nullable Instant publishedAt) {
}
