package com.studentunion.incentive.web.sync;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

import com.studentunion.shared.web.json.ExactIntegerConverter;

/**
 * 某会员在路径指定任务上的累计观测。
 * @param userId 待同步的会员标识
 * @param observedValue 非负累计进度，较小的读数不会回退进度
 */
record TaskProgressBatchItem(@NotNull UUID userId,
        @NotNull @PositiveOrZero @JsonDeserialize(converter = ExactIntegerConverter.class) Integer observedValue) {}
