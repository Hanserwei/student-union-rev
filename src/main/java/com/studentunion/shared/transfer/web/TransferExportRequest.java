package com.studentunion.shared.transfer.web;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.shared.export.ExportFormat;
import com.studentunion.shared.transfer.ExportReadStrategy;

/**
 * 以指定时间范围提交整份白名单导出。
 * @param dataset 已注册的导出数据集
 * @param format 附件格式，支持 CSV 或 XLSX
 * @param readStrategy 本任务的读取策略，为空时使用配置默认值
 * @param from UTC 起始时间，含边界，省略时不限
 * @param to UTC 结束时间，不含边界，省略时不限
 */
record TransferExportRequest(@NotBlank @Schema(example = "audit-logs") String dataset, @NotNull ExportFormat format,
        @Nullable ExportReadStrategy readStrategy, @Nullable Instant from, @Nullable Instant to) {}
