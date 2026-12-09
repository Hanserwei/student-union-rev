package com.studentunion.incentive.web.admin.account;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

import com.studentunion.incentive.domain.adjustment.AdjustmentDirection;
import com.studentunion.incentive.domain.adjustment.AdjustmentKind;
import com.studentunion.incentive.domain.adjustment.ManualAdjustment;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.web.json.ExactLongConverter;

/**
 * 对指定会员各执行一次同金额的人工订正。
 * @param batchIdempotencyKey 批次稳定键，1–40 个字符，禁止空白与控制字符
 * @param kind 要调整的积分或信誉账本
 * @param direction 增加或扣减余额的方向
 * @param amount 每名会员的正整数变动金额
 * @param reason 1–500 字的非空白原因，由单笔账务用例处理敏感内容
 * @param userIds 1–100 个互不重复的目标会员标识
 */
record BatchAdjustmentRequest(
        @NotNull @Size(min = 1, max = 40) @Pattern(regexp = "^[^\\p{Z}\\p{Cc}]+$") String batchIdempotencyKey,
        @NotNull @JsonDeserialize(converter = AdjustmentKindConverter.class) AdjustmentKind kind,
        @NotNull @JsonDeserialize(converter = AdjustmentDirectionConverter.class) AdjustmentDirection direction,
        @Positive @JsonDeserialize(converter = ExactLongConverter.class) long amount,
        @NotBlank @Size(min = 1, max = 500) String reason,
        @NotNull @ArraySchema(minItems = 1, maxItems = BatchExecutionSupport.MAX_BATCH_SIZE, uniqueItems = true)
        List<@NotNull UUID> userIds) {

    /** 固定 32 位会员后缀使重排、拆批重试仍命中原分录；最长 79 字符，符合单笔键 80 字符的上限。 */
    ManualAdjustment command(UUID userId) {
        String key = "batch:" + batchIdempotencyKey + ":" + userId.toString().replace("-", "");
        return new ManualAdjustment(kind, direction, amount, key, reason);
    }
}
