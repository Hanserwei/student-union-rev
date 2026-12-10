package com.studentunion.report.domain.review;

import java.time.Instant;
import java.util.Set;

import org.jspecify.annotations.Nullable;

/**
 * 审核员本次明确确认的事实与允许公开的核验信息。缺少任一合规事实均不能通过。
 *
 * @param findings 本次逐项确认的事实快照，未确认项不在集合中
 * @param verifiedAt 人工核验的 UTC 时刻，省略时使用本次审批时刻
 * @param publicVerifierLabel 已获授权的公开核验署名，未授权或未提供时为空
 */
public record ReportApprovalDecision(
        Set<ApprovalFinding> findings,
        @Nullable Instant verifiedAt,
        @Nullable String publicVerifierLabel) {
    /** 固化审核输入，凭证核验与聚合保存读取同一份结论。 */
    public ReportApprovalDecision {
        findings = Set.copyOf(findings);
    }

    /** 成年、合法与发布授权均须由审核员确认。 */
    public boolean complianceVerified() {
        return findings.contains(ApprovalFinding.ADULT_VERIFIED)
                && findings.contains(ApprovalFinding.CONTENT_LAWFUL)
                && findings.contains(ApprovalFinding.PUBLICATION_AUTHORIZED);
    }

    /** 表示需要核对当前报告的有效私有凭证。 */
    public boolean evidenceVerified() {
        return findings.contains(ApprovalFinding.EVIDENCE_VERIFIED);
    }

    /** 供奖励事件单独记录素材授权结论。 */
    public boolean authorizedMediaBonus() {
        return findings.contains(ApprovalFinding.MEDIA_BONUS_AUTHORIZED);
    }
}
