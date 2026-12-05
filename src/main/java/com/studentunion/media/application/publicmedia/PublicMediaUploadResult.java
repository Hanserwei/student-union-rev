package com.studentunion.media.application.publicmedia;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.media.UploadMediaType;

/**
 * 管理表单可在创建业务记录前保存该回执中的公开地址。
 *
 * @param mediaType 与真实容器签名核对后的主文件类别
 * @param url 可直接写入公开媒体字段的 HTTPS 地址或本站白名单路径
 * @param thumbnailUrl 可选缩略图的公开地址，未上传时为空
 * @param objectKey 存储按原样确认的服务端主文件键
 * @param thumbnailObjectKey 缩略图的独立对象键，未上传时为空
 * @param contentType 从主文件签名确定的 MIME 类型
 * @param sizeBytes 主文件的实测字节数
 * @param uploadedAt 本次上传分配对象键时的 UTC 时刻
 */
public record PublicMediaUploadResult(UploadMediaType mediaType, String url, @Nullable String thumbnailUrl,
        String objectKey, @Nullable String thumbnailObjectKey, String contentType, long sizeBytes, Instant uploadedAt) {}
