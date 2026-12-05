package com.studentunion.incentive.application.ledger.view;

import java.util.UUID;

import com.studentunion.incentive.domain.adjustment.AdjustmentDirection;
import com.studentunion.incentive.domain.adjustment.AdjustmentKind;
import com.studentunion.incentive.domain.adjustment.ManualAdjustment;
import com.studentunion.shared.error.ConflictException;

/**
 * 调整的那本账在入账时的余额快照；后续入账不影响重放回执。
 *
 * @param ledgerEntryId 首次成功入账产生的不可变分录标识，同键重试沿用该值
 * @param userId 本笔人工调账实际记入的站内会员账户标识
 * @param kind 本次人工订正的账本，POINTS 调整可用积分，REPUTATION 调整信誉
 * @param direction 本次订正方向，CREDIT 增加余额，DEBIT 扣减余额
 * @param amount 本次订正的正整数金额，按选定账本计为积分点数或信誉点数
 * @param balanceBefore 原分录入账前该账本的余额，按账本计为可用积分或信誉值
 * @param balanceAfter 原分录入账后该账本的余额，同键重试仍返回当时的数值
 */
public record AdjustmentReceipt(
        UUID ledgerEntryId,
        UUID userId,
        AdjustmentKind kind,
        AdjustmentDirection direction,
        long amount,
        long balanceBefore,
        long balanceAfter) {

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
