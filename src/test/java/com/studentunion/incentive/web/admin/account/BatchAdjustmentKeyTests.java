package com.studentunion.incentive.web.admin.account;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.incentive.domain.adjustment.ManualAdjustment;

import static com.studentunion.incentive.domain.adjustment.AdjustmentDirection.CREDIT;
import static com.studentunion.incentive.domain.adjustment.AdjustmentKind.POINTS;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("批次与会员共同确定人工分录的幂等键")
class BatchAdjustmentKeyTests {
    @Test
    @DisplayName("最长批次键派生的命令符合单笔上限，调整金额和调换目标顺序仍命中原键")
    void stablePerMemberKey() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        String batchKey = "账".repeat(40);
        var original = new BatchAdjustmentRequest(batchKey, POINTS, CREDIT, 1, "复核", List.of(first, second));
        var changed = new BatchAdjustmentRequest(batchKey, POINTS, CREDIT, 2, "补录", List.of(second, first));

        ManualAdjustment command = original.command(first);

        assertThat(command.idempotencyKey()).hasSize(79).isEqualTo(changed.command(first).idempotencyKey())
                .isNotEqualTo(original.command(second).idempotencyKey());
    }
}
