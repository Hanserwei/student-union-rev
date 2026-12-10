package com.studentunion.media.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.jdbc.AuditedAggregate;
import com.studentunion.shared.security.OpaqueTokens;

/** 私有凭证聚合负责认领、上传者约束、同城归属及保留期限。已认领凭证永久销毁认领密钥。 */
@Table("media_asset")
public final class MediaAsset extends AuditedAggregate {

    @Id
    private final UUID id;
    private final AccessLevel accessLevel;
    private final String storageScope;
    private final String objectKey;
    private final String contentType;
    private final long sizeBytes;
    private final String sha256;
    private final @Nullable Integer width;
    private final @Nullable Integer height;
    private final @Nullable UUID uploaderUserId;
    private final @Nullable Instant retentionExpiresAt;
    private final @Nullable CityCode cityCode;
    private final @Nullable Instant purgedAt;
    private String processingStatus = "PENDING";
    private @Nullable String claimTokenHash;
    private @Nullable String boundOwnerType;
    private @Nullable UUID boundOwnerId;

    @PersistenceCreator
    private MediaAsset(UUID id, AccessLevel accessLevel, String storageScope, String objectKey, String contentType,
            long sizeBytes, String sha256, @Nullable Integer width, @Nullable Integer height,
            @Nullable UUID uploaderUserId, @Nullable Instant retentionExpiresAt, @Nullable CityCode cityCode,
            @Nullable Instant purgedAt) {
        this.id = id;
        this.accessLevel = accessLevel;
        this.storageScope = storageScope;
        this.objectKey = objectKey;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256;
        this.width = width;
        this.height = height;
        this.uploaderUserId = uploaderUserId;
        this.retentionExpiresAt = retentionExpiresAt;
        this.cityCode = cityCode;
        this.purgedAt = purgedAt;
    }

    /** 使用已识别的图片信息登记一次待处理上传，调用方仅向聚合传入令牌指纹。 */
    public static MediaAsset privateEvidence(UUID id, EvidenceFile file, EvidenceClaim claim) {
        ImageMetadata image = file.image();
        MediaAsset asset = new MediaAsset(id, AccessLevel.PRIVATE_REVIEW_EVIDENCE, "private-review-evidence",
                file.objectKey(), image.contentType(), file.sizeBytes(), file.sha256(), image.width(), image.height(),
                claim.uploader(), claim.expiresAt(), claim.city(), null);
        asset.claimTokenHash = claim.tokenHash();
        return asset;
    }

    /** 仅供持有资产锁的媒体用例核对原件，存储标识不得进入外部投影。 */
    public String objectKey() {
        return objectKey;
    }

    /**
     * 同时检查凭证本身的归属与持有证明，避免只凭可观察到的资产 ID 盗用上传。
     * @return 通过校验的存储归属城市
     * @throws ForbiddenException 已认领、已销毁、已过期、非同城、上传主体或令牌不符
     */
    public CityCode bind(UUID reportId, String token, @Nullable UUID uploader, @Nullable CityCode reportCity,
            Instant now) {
        if (accessLevel != AccessLevel.PRIVATE_REVIEW_EVIDENCE || cityCode == null || claimTokenHash == null
                || boundOwnerId != null
                || (reportCity != null && !reportCity.equals(cityCode))
                || purgedAt != null || retentionExpiresAt == null || !now.isBefore(retentionExpiresAt)
                || (uploaderUserId != null && !uploaderUserId.equals(uploader)) || processingStatus.equals("FAILED")
                || !MessageDigest.isEqual(claimTokenHash.getBytes(StandardCharsets.US_ASCII),
                        OpaqueTokens.hash(token).getBytes(StandardCharsets.US_ASCII))) {
            throw new ForbiddenException("无权认领该审核凭证");
        }
        boundOwnerType = "REPORT";
        boundOwnerId = reportId;
        claimTokenHash = null;
        return cityCode;
    }
}
