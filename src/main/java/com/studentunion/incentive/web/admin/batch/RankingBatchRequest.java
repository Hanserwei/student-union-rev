package com.studentunion.incentive.web.admin.batch;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 补结选中的 UTC 自然日，最早的日期优先执行。
 * @param statDates 1–31 个不同统计日
 */
record RankingBatchRequest(
        @NotNull @Size(min = 1, max = MAX_DAYS) @ArraySchema(uniqueItems = true)
        List<@NotNull LocalDate> statDates) {
    static final int MAX_DAYS = 31;
}
