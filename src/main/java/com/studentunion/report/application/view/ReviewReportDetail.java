package com.studentunion.report.application.view;

import java.util.List;
import java.util.UUID;

import com.studentunion.media.ReviewEvidenceSummary;
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.report.domain.review.ReviewStatus;

/** 审核工作区的内容快照，附件只携带白名单元数据，文件须单独鉴权。 */
public record ReviewReportDetail(UUID reportId, UUID listingId, ReviewStatus status, ReportContent content,
        List<ReviewEvidenceSummary> evidences) {}
