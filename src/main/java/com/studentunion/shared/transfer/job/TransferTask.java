package com.studentunion.shared.transfer.job;

import java.util.UUID;

import com.studentunion.shared.export.ExportFormat;

/**
 * 工作者从已提交任务恢复的执行输入，无需继承 HTTP 线程的安全上下文。
 * @param id 任务标识，也是私有工作目录的名称
 * @param direction 导入或导出
 * @param dataset 已注册的数据集标识
 * @param format 上传或下载附件格式
 * @param params 创建时保存的参数快照
 * @param traceId 创建请求的服务端追踪标识
 */
public record TransferTask(UUID id, TransferDirection direction, String dataset, ExportFormat format,
        TransferParameters params, String traceId) {}
