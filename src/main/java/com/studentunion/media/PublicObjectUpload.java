package com.studentunion.media;

import java.io.InputStream;
import java.util.Objects;

import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.media.MediaFileFormat;

/**
 * 已核验文件签名的单次上传。
 *
 * @param objectKey 服务端生成的用途、UTC 年月和随机文件名
 * @param contentType 根据文件签名确定的 MIME 类型
 * @param sizeBytes 经有界读取实测的文件长度
 * @param content 从第一个字节开始的原始流，由调用方关闭
 */
public record PublicObjectUpload(String objectKey, String contentType, long sizeBytes, InputStream content) {

    /** @throws IllegalArgumentException 对象键、类型或长度不满足公开写入契约 */
    public PublicObjectUpload {
        if (!PublicMediaUrl.isObjectKey(objectKey) || sizeBytes <= 0) {
            throw new IllegalArgumentException("公开对象的键或长度无效");
        }
        String extension = objectKey.substring(objectKey.lastIndexOf('.') + 1);
        if (!MediaFileFormat.fromExtension(extension).contentType().equals(contentType)) {
            throw new IllegalArgumentException("公开对象类型与扩展名不符");
        }
        Objects.requireNonNull(content, "公开对象内容不能为空");
    }
}
