package com.studentunion.incentive.web.admin.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

import com.studentunion.incentive.domain.adjustment.AdjustmentDirection;
import com.studentunion.incentive.domain.adjustment.AdjustmentKind;
import com.studentunion.incentive.domain.adjustment.ManualAdjustment;
import com.studentunion.shared.web.json.ExactLongConverter;

/**
 * 管理员只能提交正金额，服务端依据方向生成不可变分录的有符号差额。
 *
 * @param kind 本次人工订正的账本，POINTS 调整可用积分，REPUTATION 调整信誉
 * @param direction 本次订正方向，CREDIT 增加余额，DEBIT 扣减余额
 * @param amount 本次订正的正整数金额，按选定账本计为积分点数或信誉点数
 * @param idempotencyKey 人工订正的全局请求键，1 至 80 个字符，禁止空白键及控制字符
 * @param reason 供会员账单和后台审计使用的订正原因，非空白且最多 500 个字符，敏感内容会隐去
 */
record AdjustmentRequest(
        @NotNull @JsonDeserialize(converter = AdjustmentKindConverter.class) AdjustmentKind kind,
        @NotNull @JsonDeserialize(converter = AdjustmentDirectionConverter.class) AdjustmentDirection direction,
        @Positive @JsonDeserialize(converter = ExactLongConverter.class) long amount,
        @NotBlank @Size(max = 80) @Pattern(regexp = "[^\\p{Cc}]*") String idempotencyKey,
        @NotBlank @Size(max = 500) String reason) {

    ManualAdjustment command() {
        return new ManualAdjustment(kind, direction, amount, idempotencyKey, reason);
    }
}
