package com.studentunion.content.web.admin.batch;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.jspecify.annotations.Nullable;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.CityCode;

/** 公告与娱乐文章可共用计划生效时刻，省略时沿用单条发布的 UTC 时钟。 */
record BatchContentPublishRequest(
        @Nullable @Pattern(regexp = CityCode.REGEX) String cityCode,
        @Nullable Instant publishedAt,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@Valid VersionedTarget<UUID>> items) {}
