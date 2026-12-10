package com.studentunion.shared.transfer.job;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.transfer.ExportReadStrategy;
import com.studentunion.shared.transfer.ImportWriteStrategy;

/**
 * 提交时冻结实际执行策略，使配置变更后的排队任务仍可重现。
 * @param readStrategy 导出读取方式，导入为空
 * @param writeStrategy 导入写入方式，导出为空
 * @param from 导出时间下界，包含该时刻，空表示不限
 * @param to 导出时间上界，不含该时刻，空表示不限
 */
public record TransferParameters(@Nullable ExportReadStrategy readStrategy, @Nullable ImportWriteStrategy writeStrategy,
        @Nullable Instant from, @Nullable Instant to) {
    /** 时间范围使用 UTC 半开区间。 */
    public TransferParameters {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("起始时间不能晚于结束时间");
        }
    }
}
