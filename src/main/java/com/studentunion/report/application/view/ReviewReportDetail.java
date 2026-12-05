package com.studentunion.report.application.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.media.ReviewEvidenceSummary;
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReviewStatus;

/**
 * 审核工作区的内容快照，附件只携带白名单元数据，文件须单独鉴权。
 *
 * @param reportId 本次投稿的报告标识，用于定位报告及其审核流水
 * @param listingId 被评价档案的稳定标识，按报告所属城市核对归属
 * @param status 该报告当前的人工审核进度，合规撤销后仍保留已通过的事实
 * @param content 审核员复核的完整投稿内容，含正文、评分与结构化描述
 * @param evidences 当前审核员可读取的凭证元数据，下载文件时须另行鉴权
 * @param complianceStatus 报告当前的合规结论，撤销后立即失去公开资格
 * @param pinned 该报告在所属档案的公开列表中是否优先展示
 * @param version 工作台读到的报告聚合版本，后续写入以此检测并发修改
 * @param displayCode 关联档案当前的公开展示编号，在所属城市内定位
 * @param stageName 关联档案对外使用的花名
 * @param anonymous 是否隐藏公开署名，游客提交的报告始终匿名
 * @param guestSubmission 投稿时是否没有站内账号，用于区分游客与匿名会员
 * @param hasVerifiedEvidence 审核员确认报告的私有体验凭证有效。与授权实拍奖励分别判定
 * @param authorizedMediaBonus 审核员独立确认素材符合实拍奖励条件的标记
 * @param verifiedAt 人工核验报告的 UTC 时刻，尚无核验记录时为空
 * @param publicVerifierLabel 独立授权的公开核验署名，空值表示未提供可展示的署名
 * @param rejectionReason 驳回时记录的反馈内容，未被驳回时为空
 * @param publishedAt 本次有效发布的 UTC 起点，待审、驳回或撤销合规后为空
 * @param createdAt 服务端记录报告初次提交的 UTC 时刻
 */
public record ReviewReportDetail(
        UUID reportId,
        UUID listingId,
        ReviewStatus status,
        ReportContent content,
        List<ReviewEvidenceSummary> evidences,
        ComplianceStatus complianceStatus,
        boolean pinned,
        long version,
        String displayCode,
        String stageName,
        boolean anonymous,
        boolean guestSubmission,
        boolean hasVerifiedEvidence,
        boolean authorizedMediaBonus,
        @Nullable Instant verifiedAt,
        @Nullable String publicVerifierLabel,
        @Nullable String rejectionReason,
        @Nullable Instant publishedAt,
        Instant createdAt) {}
