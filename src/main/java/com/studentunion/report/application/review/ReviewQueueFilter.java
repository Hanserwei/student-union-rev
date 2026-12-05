package com.studentunion.report.application.review;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewStatus;

/**
 * 授权城市内的组合筛选，审核状态为空表示包含所有历史状态。
 *
 * @param reviewStatus 筛选指定审核状态，空值表示包含全部审核状态
 * @param complianceStatus 筛选指定合规结论，空值表示不限制合规状态
 * @param listingId 只返回关联此档案的报告，空值表示不限制档案
 * @param hasEvidence true 仅筛有凭证，false 仅筛无凭证，空值不限制
 * @param pinned true 仅筛置顶项，false 仅筛普通项，空值不限制
 */
public record ReviewQueueFilter(
        @Nullable ReviewStatus reviewStatus,
        @Nullable ComplianceStatus complianceStatus,
        @Nullable UUID listingId,
        @Nullable Boolean hasEvidence,
        @Nullable Boolean pinned) {
}
