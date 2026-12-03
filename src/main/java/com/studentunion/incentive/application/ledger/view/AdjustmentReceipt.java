package com.studentunion.incentive.application.ledger.view;

import java.util.UUID;

import com.studentunion.incentive.domain.adjustment.AdjustmentDirection;
import com.studentunion.incentive.domain.adjustment.AdjustmentKind;
import com.studentunion.incentive.domain.adjustment.ManualAdjustment;
import com.studentunion.shared.error.ConflictException;

/** 调整的那本账在入账时的余额快照；后续入账不影响重放回执。 */
public record AdjustmentReceipt(UUID ledgerEntryId, UUID userId, AdjustmentKind kind,
        AdjustmentDirection direction, long amount, long balanceBefore, long balanceAfter) {

    /**
     * 核对全局幂等键对应的业务指令，原因不参与资金身份比较。
     * @throws ConflictException 同键已用于不同目标、账本、方向或金额
     */
    public void requireMatch(UUID target, ManualAdjustment command) {
        if (!userId.equals(target) || kind != command.kind() || direction != command.direction()
                || amount != command.amount()) {
            throw new ConflictException("该幂等键已用于另一笔调账");
        }
    }
}
