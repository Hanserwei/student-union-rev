package com.studentunion.media.application;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * 私有凭证存储目录、上传限制、保留期限。
 *
 * @param privateEvidenceRoot 服务端保存审核原件与预览的私有根目录，默认 ./var/private-review-evidence
 * @param maxFileSize 单份原始凭证的最大字节量，默认 10 MB，须小于 Integer.MAX_VALUE
 * @param retention 凭证自上传起的正数保留时长，默认 30 天，到期后进入销毁队列
 * @param orphanRetention 未认领上传可保留的正数时长，默认 24 小时，达到阈值后可由扫描器销毁
 */
@ConfigurationProperties("app.media")
public record MediaProperties(
        @DefaultValue("./var/private-review-evidence") Path privateEvidenceRoot,
        @DefaultValue("10MB") DataSize maxFileSize,
        @DefaultValue("30d") Duration retention,
        @DefaultValue("24h") Duration orphanRetention) {

    /** 上限必须适合内存有界读取，常规与未认领保留期独立配置且均须为正数。 */
    public MediaProperties {
        if (maxFileSize.toBytes() < 1 || maxFileSize.toBytes() >= Integer.MAX_VALUE
                || !retention.isPositive() || !orphanRetention.isPositive()) {
            throw new IllegalArgumentException("私有凭证存储上限或保留期限无效");
        }
    }
}
