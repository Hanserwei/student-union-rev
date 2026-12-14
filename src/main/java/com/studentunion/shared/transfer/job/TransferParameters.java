package com.studentunion.shared.transfer.job;

import java.time.Instant;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.transfer.ExportReadStrategy;
import com.studentunion.shared.transfer.ImportWriteStrategy;

/**
 * 提交时冻结实际执行策略，使配置变更后的排队任务仍可重现。
 * @param readStrategy 导出读取方式，导入为空
 * @param writeStrategy 仅表格导入使用的批写策略，导出和结构化文件导入均为空
 * @param from 导出时间下界，包含该时刻，空表示不限
 * @param to 导出时间上界，不含该时刻，空表示不限
 * @param options 文件导入的覆盖参数，旧任务未保存时按空集合处理
 */
public record TransferParameters(@Nullable ExportReadStrategy readStrategy, @Nullable ImportWriteStrategy writeStrategy,
        @Nullable Instant from, @Nullable Instant to, @Nullable Map<String, String> options) {
    /** 时间范围使用 UTC 半开区间。 */
    public TransferParameters {
        if (options != null)
            options = Map.copyOf(options);
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("起始时间不能晚于结束时间");
        }
    }

    /** 兼容尚未记录覆盖参数的历史任务。 */
    @Override
    public Map<String, String> options() {
        return options == null ? Map.of() : options;
    }
}
