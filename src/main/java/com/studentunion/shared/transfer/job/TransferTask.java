package com.studentunion.shared.transfer.job;

import java.util.UUID;

import com.studentunion.shared.transfer.TransferFormat;

/**
 * 工作者从已提交任务恢复的执行输入，无需继承 HTTP 线程的安全上下文。
 * @param id 任务标识，也是私有工作目录的名称
 * @param direction 导入或导出
 * @param dataset 已注册的数据集标识
 * @param format 上传或下载附件格式
 * @param params 创建时保存的参数快照
 * @param createdBy 经认证的任务提交人，后台按此标识填写聚合审计字段
 * @param traceId 创建请求的服务端追踪标识
 */
public record TransferTask(UUID id, TransferDirection direction, String dataset, TransferFormat format,
        TransferParameters params, UUID createdBy, String traceId) {}
