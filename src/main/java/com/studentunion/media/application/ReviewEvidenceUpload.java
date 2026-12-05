package com.studentunion.media.application;

import java.util.UUID;

/**
 * 上传后一次性交付的认领票据，不携带对象键、URL 或其他存储定位信息。
 *
 * @param assetId 本次创建的私有审核资产 UUID
 * @param claimToken 仅此次上传回执交付的原始认领令牌，提交报告时与资产标识配对
 * @param contentType 根据实际上传内容识别的原件 MIME 类型
 * @param sizeBytes 原始凭证的文件大小，单位为字节
 * @param processingStatus 上传完成时资产的处理状态，预览由后台任务生成
 */
public record ReviewEvidenceUpload(
        UUID assetId,
        String claimToken,
        String contentType,
        long sizeBytes,
        String processingStatus) {

    /** 防止日志从回执获取仍有效的认领令牌。 */
    @Override
    public String toString() {
        return "ReviewEvidenceUpload[assetId=" + assetId + "]";
    }
}
