package com.studentunion.media.application;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/** 私有凭证存储目录、上传限制、保留期限。 */
@ConfigurationProperties("app.media")
public record MediaProperties(
        @DefaultValue("./var/private-review-evidence") Path privateEvidenceRoot,
        @DefaultValue("10MB") DataSize maxFileSize,
        @DefaultValue("30d") Duration retention) {

    /** 上限必须适合内存有界读取，保留期限须为正数。 */
    public MediaProperties {
        if (maxFileSize.toBytes() < 1 || maxFileSize.toBytes() >= Integer.MAX_VALUE
                || retention.isNegative() || retention.isZero()) {
            throw new IllegalArgumentException("私有凭证存储上限或保留期限无效");
        }
    }
}
