package com.studentunion.shared.transfer.job;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.transfer.TransferFormat;

/**
 * 管理端任务元数据，附件仅暴露下载可用性。
 * @param id 任务标识
 * @param direction 导入或导出
 * @param dataset 业务数据集
 * @param format 上传或导出格式
 * @param params 提交时冻结的读取或写入参数
 * @param status 当前任务状态
 * @param totalRows 完整读到文件或结果集末尾后确定的数据行数，未完成时为空
 * @param processedRows 已处理的输入行数，包含被拒绝的行
 * @param failedRows 校验未通过或被业务拒绝的行数
 * @param resultAvailable 导出产物仍在保留期内
 * @param errorsAvailable 错误明细仍在保留期内
 * @param fileSizeBytes 导出成品或上传原件的字节数
 * @param durationMs 从开始执行至终态的毫秒数，未结束时为空
 * @param createdBy 提交任务的管理员 UUID
 * @param traceId 提交请求的链路标识
 * @param errorMessage 任务整体失败时可公开的原因
 * @param createdAt 提交时刻
 * @param startedAt 开始执行时刻，未开始时为空
 * @param finishedAt 进入终态的时刻，尚未结束时为空
 * @param version 取消请求须回传的已读版本
 */
public record TransferJobView(UUID id, TransferDirection direction, String dataset, TransferFormat format,
        TransferParameters params, TransferStatus status, @Nullable Long totalRows, long processedRows, long failedRows,
        boolean resultAvailable, boolean errorsAvailable, long fileSizeBytes, @Nullable Long durationMs,
        UUID createdBy, String traceId, @Nullable String errorMessage, Instant createdAt, @Nullable Instant startedAt,
        @Nullable Instant finishedAt, long version) {}
