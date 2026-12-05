package com.studentunion.media;

import java.time.Instant;
import java.util.UUID;

/**
 * 审核员可见的凭证元数据白名单，存储键与二进制内容不属于该投影。
 *
 * @param assetId 获准查看的私有审核资产标识
 * @param contentType 从原始凭证内容识别的图片 MIME 类型
 * @param sizeBytes 原始上传文件的字节数
 * @param processingStatus 私有凭证的处理状态，反映预览是否就绪
 * @param createdAt 私有凭证登记的 UTC 时间
 */
public record ReviewEvidenceSummary(
        UUID assetId,
        String contentType,
        long sizeBytes,
        String processingStatus,
        Instant createdAt) {
}
