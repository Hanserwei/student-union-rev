package com.studentunion.shared.export;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import com.studentunion.shared.export.writer.ExportWriter;

/**
 * 同步下载配额与 XLSX 物理行上限。SQL 需要额外一行来判定整份下载是否超限。
 * @param syncMaxRows 单次同步下载允许的数据行数，不含表头
 * @param maxRowsPerSheet 单个工作表的总行数，包含一行重复表头
 */
@Validated
@ConfigurationProperties("app.export")
public record ExportProperties(
        @DefaultValue("10000") @Min(1) @Max(Integer.MAX_VALUE - 1) int syncMaxRows,
        @DefaultValue("500000") @Min(2) @Max(ExportWriter.XLSX_MAX_ROWS) int maxRowsPerSheet) {}
