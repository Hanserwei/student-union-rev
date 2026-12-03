package com.studentunion.media.application;

import java.util.UUID;

/** 上传后一次性交付的认领票据，不携带对象键、URL 或其他存储定位信息。 */
public record ReviewEvidenceUpload(UUID assetId, String claimToken, String contentType, long sizeBytes,
        String processingStatus) {

    /** 防止日志从回执获取仍有效的认领令牌。 */
    @Override
    public String toString() {
        return "ReviewEvidenceUpload[assetId=" + assetId + "]";
    }
}
