package com.studentunion.shared.batch;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/**
 * 按执行顺序保留全部单项结果的不可变回执。
 * @param totalCount 请求目标总数
 * @param succeededCount 独立提交成功的目标数
 * @param failedCount 操作失败的目标数
 * @param items 按执行顺序排列的成功和失败明细
 */
public record BatchOperationResult(int totalCount, int succeededCount, int failedCount, @NotNull List<BatchItemResult> items) {

    /** @throws IllegalArgumentException 明细数量或成功、失败计数不一致 */
    public BatchOperationResult {
        items = List.copyOf(items);
        if (items.size() != totalCount || succeededCount < 0 || failedCount < 0
                || succeededCount != totalCount - failedCount) {
            throw new IllegalArgumentException("批量操作的计数与明细数量不一致");
        }
    }
}
