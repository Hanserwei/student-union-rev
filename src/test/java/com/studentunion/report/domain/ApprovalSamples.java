package com.studentunion.report.domain;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;

import org.jspecify.annotations.Nullable;

import com.studentunion.report.domain.review.ApprovalFinding;
import com.studentunion.report.domain.review.ReportApprovalDecision;

/** 已完成三项合规核验的测试样本，可按场景补充凭证或素材奖励结论。 */
public final class ApprovalSamples {
    private ApprovalSamples() {}

    /** 建立合规确认齐全的样本，未传入的可选核验事实保持未确认。 */
    public static ReportApprovalDecision confirmed(@Nullable Instant at, @Nullable String label,
            ApprovalFinding... extra) {
        EnumSet<ApprovalFinding> findings = EnumSet.of(
                ApprovalFinding.ADULT_VERIFIED, ApprovalFinding.CONTENT_LAWFUL, ApprovalFinding.PUBLICATION_AUTHORIZED);
        Collections.addAll(findings, extra);
        return new ReportApprovalDecision(findings, at, label);
    }
}
