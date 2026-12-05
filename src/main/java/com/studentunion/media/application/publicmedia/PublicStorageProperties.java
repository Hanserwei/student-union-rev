package com.studentunion.media.application.publicmedia;

import java.net.URI;
import java.nio.file.Path;
import java.util.Arrays;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

import com.studentunion.shared.domain.ExternalUrl;

/**
 * 公开存储适配器和流式上传上限。
 *
 * @param provider 部署选择的适配器名称，内置实现为 local
 * @param publicBaseUrl 对象键的 HTTPS 父路径，开发环境可省略以使用同源读取
 * @param imageMaxSize 每份图片（含缩略图）的最大字节数
 * @param videoMaxSize 每份视频的最大字节数
 * @param localRoot 本地适配器独占的公开存储目录
 */
@ConfigurationProperties("app.media.public-storage")
public record PublicStorageProperties(@DefaultValue("local") String provider, @Nullable String publicBaseUrl,
        @DefaultValue("10MB") DataSize imageMaxSize, @DefaultValue("50MB") DataSize videoMaxSize,
        @DefaultValue("./var/public-media") Path localRoot) {

    /** @throws IllegalArgumentException 容量为非正数，或公开基址含凭据、查询、片段或路径回退 */
    public PublicStorageProperties {
        if (imageMaxSize.toBytes() < 1 || videoMaxSize.toBytes() < 1) {
            throw new IllegalArgumentException("公开图片与视频的大小上限必须为正数");
        }
        // 部署模板允许基址留空，本地模式此时返回本站路径。
        if ("".equals(publicBaseUrl)) {
            publicBaseUrl = null;
        }
        if (publicBaseUrl != null) {
            new ExternalUrl(publicBaseUrl);
            URI base = URI.create(publicBaseUrl);
            // 浏览器也会规范化百分号编码的点段，需按解码后的路径识别前缀回退。
            boolean dotSegment = Arrays.stream(base.getPath().split("/"))
                    .anyMatch(segment -> ".".equals(segment) || "..".equals(segment));
            if (base.getRawQuery() != null || base.getRawFragment() != null || dotSegment
                    || !base.equals(base.normalize())) {
                throw new IllegalArgumentException("公开存储基址必须是规范的 HTTPS 地址，且不含查询或片段");
            }
        }
    }
}
