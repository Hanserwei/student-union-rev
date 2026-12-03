package com.studentunion.incentive.web.admin.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import com.studentunion.incentive.domain.adjustment.AdjustmentDirection;
import com.studentunion.incentive.domain.adjustment.AdjustmentKind;
import com.studentunion.incentive.domain.adjustment.ManualAdjustment;

/** 管理员只能提交正金额，服务端依据方向生成不可变分录的有符号差额。 */
record AdjustmentRequest(@NotNull AdjustmentKind kind, @NotNull AdjustmentDirection direction,
        @Positive long amount, @NotBlank @Size(max = 80) @Pattern(regexp = "[^\\p{Cc}]*") String idempotencyKey,
        @NotBlank @Size(max = 500) String reason) {

    ManualAdjustment command() {
        return new ManualAdjustment(kind, direction, amount, idempotencyKey, reason);
    }
}
