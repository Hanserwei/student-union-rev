package com.studentunion.report.web.review;

import java.time.Instant;
import java.util.EnumSet;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.report.domain.review.ApprovalFinding;
import com.studentunion.report.domain.review.ReportApprovalDecision;

/**
 * 三项合规结论须独立确认。奖励素材授权与私有凭证真实性分别判定。
 *
 * @param adultVerified 审核员是否已独立核实所有相关主体满足成年要求
 * @param contentLawful 审核员是否已确认报告内容合法
 * @param publicationAuthorized 审核员是否已核实报告具备必要的公开发布授权
 * @param evidenceVerified 本次决定是否确认私有凭证有效，与实拍奖励的授权判定独立
 * @param authorizedMediaBonus 审核员独立确认素材符合实拍奖励条件的标记
 * @param verifiedAt 人工核验发生的 UTC 时刻，不能晚于审批时刻，省略时取服务端当前时间
 * @param publicSignatureAuthorized 审核员是否获准在公开核验结果中展示指定署名
 * @param publicVerifierLabel 拟公开的核验署名，最多 80 个 Unicode 码点，空值或未授权时不展示
 * @param expectedVersion 客户端读取报告时的非负聚合版本，用于乐观锁校验
 */
record ApprovalRequest(
        boolean adultVerified,
        boolean contentLawful,
        boolean publicationAuthorized,
        boolean evidenceVerified,
        boolean authorizedMediaBonus,
        @Nullable Instant verifiedAt,
        boolean publicSignatureAuthorized,
        @Nullable String publicVerifierLabel,
        @NotNull @PositiveOrZero Long expectedVersion) {

    ReportApprovalDecision toDecision() {
        EnumSet<ApprovalFinding> findings = EnumSet.noneOf(ApprovalFinding.class);
        if (adultVerified) {
            findings.add(ApprovalFinding.ADULT_VERIFIED);
        }
        if (contentLawful) {
            findings.add(ApprovalFinding.CONTENT_LAWFUL);
        }
        if (publicationAuthorized) {
            findings.add(ApprovalFinding.PUBLICATION_AUTHORIZED);
        }
        if (evidenceVerified) {
            findings.add(ApprovalFinding.EVIDENCE_VERIFIED);
        }
        if (authorizedMediaBonus) {
            findings.add(ApprovalFinding.MEDIA_BONUS_AUTHORIZED);
        }
        return new ReportApprovalDecision(findings, verifiedAt, publicSignatureAuthorized ? publicVerifierLabel : null);
    }
}
