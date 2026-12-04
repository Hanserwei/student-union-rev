package com.studentunion.report.application.admin;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewStatus;

/** 运营工作台的一条报告，档案使用当前编号，凭证仅显示提交数量。 */
public record AdminReportRow(UUID reportId, String cityCode, UUID listingId, String displayCode, String stageName,
        ReviewStatus reviewStatus, ComplianceStatus complianceStatus, boolean pinned, int evidenceCount,
        Instant createdAt, @Nullable Instant publishedAt, long version) {}
