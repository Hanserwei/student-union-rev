package com.studentunion.shared.transfer;

import java.nio.file.Path;
import java.time.Duration;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * 各方向的并发及磁盘排队配额相互独立。游标还需保留进度事务使用的连接池余量。
 * @param workDirectory 私有受管目录，一个数据库对应同一工作卷
 * @param exportConcurrency 最大同时运行的导出数
 * @param importConcurrency 最大同时运行的导入及接收中的上传数
 * @param queueCapacity 每个方向额外允许的等待任务数
 * @param fetchSize 游标预取量和 Keyset 每页行数
 * @param batchSize 单次导入事务缓冲的行数
 * @param progressInterval 导出进度的持久化行间隔
 * @param retention 成功附件自完成起的保留时间
 * @param maxUploadSize 单个导入原件的字节配额，还受 Servlet multipart 上限约束
 * @param readStrategy 未指定时使用的导出策略
 * @param writeStrategy 未指定时使用的导入策略
 */
@ConfigurationProperties("app.transfer")
@Validated
public record TransferProperties(@DefaultValue("var/data-transfer") Path workDirectory,
        @DefaultValue("2") @Min(1) @Max(64) int exportConcurrency,
        @DefaultValue("1") @Min(1) @Max(64) int importConcurrency,
        @DefaultValue("32") @Min(0) @Max(1000) int queueCapacity,
        @DefaultValue("2000") @Min(1) @Max(100000) int fetchSize,
        @DefaultValue("2000") @Min(1) @Max(10000) int batchSize,
        @DefaultValue("10000") @Min(1) int progressInterval,
        @DefaultValue("24h") Duration retention, @DefaultValue("512MB") DataSize maxUploadSize,
        @DefaultValue("KEYSET") ExportReadStrategy readStrategy,
        @DefaultValue("JDBC_BATCH") ImportWriteStrategy writeStrategy) {
    /** 拒绝会导致附件立即过期或无法接收任何文件的配置。 */
    public TransferProperties {
        if (!retention.isPositive() || maxUploadSize.toBytes() < 1) {
            throw new IllegalArgumentException("任务保留时间和上传上限必须为正数");
        }
    }
}
