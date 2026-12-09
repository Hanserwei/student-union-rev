package com.studentunion.identity.web.admin.batch;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.domain.CityCode;

/**
 * 为选中的审核员指定相同的完整分城集合。
 * @param reason 调配原因，1–500 字且须含非空白字符
 * @param cityCodes 目标启用城市，空集合撤回全部动态分城
 * @param userIds 目标账号标识，1–100 个且互不重复
 */
record BatchReviewCitiesRequest(
        @NotBlank @Size(min = 1, max = 500) String reason,
        @NotNull Set<@NotNull @Pattern(regexp = CityCode.REGEX) String> cityCodes,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE, uniqueItems = true)
        List<@NotNull UUID> userIds) {}
