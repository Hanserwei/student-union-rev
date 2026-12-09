package com.studentunion.content.web.admin.batch;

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

/** 批量启停通知，须显式选择目标状态。 */
record BatchNoticeStatusRequest(
        @NotNull Boolean enabled,
        @Nullable @Pattern(regexp = CityCode.REGEX) String cityCode,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE)
        List<@Valid VersionedTarget<UUID>> items) {}
