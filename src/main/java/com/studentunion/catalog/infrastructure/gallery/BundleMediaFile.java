package com.studentunion.catalog.infrastructure.gallery;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.shared.media.InspectedMediaFile;
import com.studentunion.shared.media.MediaUploadInspector;
import com.studentunion.shared.media.UploadMediaType;

/**
 * 由文件头和实际读到的字节数确定导入媒体的真实类别，忽略文件名与客户端 MIME。
 * @param type 图库的实测媒体类型
 * @param inspected 存储所需精确长度与容器签名
 */
public record BundleMediaFile(MediaType type, InspectedMediaFile inspected) {
    /** 资料包硬上限不因部署调高通用上传限额而放宽。 */
    public static final long VIDEO_LIMIT = 50L << 20;
    private static final long IMAGE_LIMIT = 10L << 20;

    /**
     * 固定缓冲区读完整个原件，流由调用方负责关闭。
     * @throws IOException 原件读取失败
     */
    public static BundleMediaFile inspect(InputStream content) throws IOException {
        var input = new BufferedInputStream(content);
        UploadMediaType category = MediaUploadInspector.detectType(input);
        long limit = category == UploadMediaType.IMAGE ? IMAGE_LIMIT : VIDEO_LIMIT;
        return new BundleMediaFile(MediaType.valueOf(category.name()),
                MediaUploadInspector.copyTo(input, OutputStream.nullOutputStream(), category, limit));
    }
}
