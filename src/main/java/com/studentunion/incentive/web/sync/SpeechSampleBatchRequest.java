package com.studentunion.incentive.web.sync;

import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * 可信采集方按 Telegram 用户及 UTC 日期提交累计快照。
 * @param items 1–200 条采样，同一外部标识与统计日的组合只允许出现一次
 */
record SpeechSampleBatchRequest(
        @NotNull @ArraySchema(minItems = 1, maxItems = MAX_SAMPLES)
        List<@NotNull @Valid SpeechSampleRequest> items) {
    static final int MAX_SAMPLES = 200;
}
