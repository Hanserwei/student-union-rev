package com.studentunion.media.application;

import java.time.Clock;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.media.ReviewEvidenceClaim;
import com.studentunion.media.ReviewEvidencePort;
import com.studentunion.media.ReviewEvidenceSummary;
import com.studentunion.media.audit.EvidenceAuditLog;
import com.studentunion.media.domain.BinaryObjectStorage;
import com.studentunion.media.domain.MediaAsset;
import com.studentunion.media.domain.MediaAssetRepository;
import com.studentunion.media.infrastructure.EvidenceMetadataReader;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.shared.web.city.CityContextHolder;

/** 协调跨模块的凭证归属变更，以及审核角色、城市授权和报告归属三重读取约束。 */
@Service
@Transactional
class ReviewEvidenceService implements ReviewEvidencePort {

    private final MediaAssetRepository assets;
    private final BinaryObjectStorage objects;
    private final EvidenceMetadataReader reader;
    private final EvidenceAuditLog audit;
    private final CurrentUserResolver actors;
    private final ReviewCityAuthorizer authorization;
    private final Clock clock;

    ReviewEvidenceService(MediaAssetRepository assets, BinaryObjectStorage objects, EvidenceMetadataReader reader,
            EvidenceAuditLog audit, CurrentUserResolver actors, ReviewCityAuthorizer authorization, Clock clock) {
        this.assets = assets;
        this.objects = objects;
        this.reader = reader;
        this.audit = audit;
        this.actors = actors;
        this.authorization = authorization;
        this.clock = clock;
    }

    @Override
    public void bindToReport(UUID reportId, List<ReviewEvidenceClaim> claims, @Nullable UUID uploaderUserId) {
        bindClaims(reportId, claims, uploaderUserId, CityContextHolder.currentCity().orElse(null));
    }

    @Override
    public void bindToReport(UUID reportId, List<ReviewEvidenceClaim> claims, @Nullable UUID uploaderUserId, CityCode city) {
        bindClaims(reportId, claims, uploaderUserId, city);
    }

    /** 无 Web 上下文时，从第一份合格凭证确定该批城市。后续凭证仍须遵守同城约束。 */
    private void bindClaims(UUID reportId, List<ReviewEvidenceClaim> claims, @Nullable UUID uploaderUserId,
            @Nullable CityCode city) {
        List<ReviewEvidenceClaim> ordered = orderedClaims(claims);
        CurrentUser actor = actors.resolve();
        for (ReviewEvidenceClaim claim : ordered) {
            try {
                MediaAsset asset = assets.lockById(claim.assetId())
                        .orElseThrow(() -> new ForbiddenException("无权认领该审核凭证"));
                city = asset.bind(reportId, claim.claimToken(), uploaderUserId, city, clock.instant());
                // 若销毁原件后进程崩溃，数据库标记可能尚未提交。持锁并验证认领权后才探测原件，
                // 避免缺件资产绑入报告并退出孤立清理队列。
                if (!objects.exists(asset.objectKey())) {
                    throw new ForbiddenException("无权认领该审核凭证");
                }
                assets.save(asset);
                audit.granted("BIND_REPORT", claim.assetId(), reportId, actor, city);
            } catch (ForbiddenException exception) {
                audit.denied("BIND_REPORT", claim.assetId(), reportId, actor, city, "认领校验失败");
                throw exception;
            }
        }
    }

    private static List<ReviewEvidenceClaim> orderedClaims(List<ReviewEvidenceClaim> claims) {
        Set<UUID> ids = new HashSet<>();
        for (ReviewEvidenceClaim claim : claims) {
            if (claim == null || claim.assetId() == null || claim.claimToken() == null || claim.claimToken().length() > 128
                    || !ids.add(claim.assetId())) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "凭证无效或重复");
            }
        }
        // 所有并发事务按相同顺序申请对象锁，避免两份部分重叠的批量认领互相等待。
        return claims.stream().sorted(Comparator.comparing(ReviewEvidenceClaim::assetId)).toList();
    }

    @Override
    public List<ReviewEvidenceSummary> listReportEvidencesForReviewer(UUID reportId, CurrentUser actor, CityCode city) {
        if (!authorization.mayReview(actor, city)) {
            audit.denied("READ_METADATA", null, reportId, actor, city, "缺少审核角色或城市授权");
            throw new ForbiddenException("无权读取该报告的审核凭证");
        }
        List<ReviewEvidenceSummary> summaries = reader.list(reportId, city, clock.instant());
        summaries.forEach(summary -> audit.granted("READ_METADATA", summary.assetId(), reportId, actor, city));
        return summaries;
    }
}
