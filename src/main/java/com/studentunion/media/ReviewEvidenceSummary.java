package com.studentunion.media;

import java.time.Instant;
import java.util.UUID;

/** 审核员可见的凭证元数据白名单，存储键与二进制内容不属于该投影。 */
public record ReviewEvidenceSummary(UUID assetId, String contentType, long sizeBytes,
        String processingStatus, Instant createdAt) {
}
