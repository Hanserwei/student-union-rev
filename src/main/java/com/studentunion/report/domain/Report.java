package com.studentunion.report.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.annotation.Transient;
import org.springframework.data.domain.AfterDomainEventPublication;
import org.springframework.data.domain.DomainEvents;
import org.springframework.data.relational.core.mapping.Embedded;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.report.ReportApprovedEvent;
import com.studentunion.report.ReportSubmittedEvent;
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.report.domain.form.ReportFormOptions;
import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.domain.review.ReportApprovalDecision;
import com.studentunion.report.domain.review.ReportReviewEvent;
import com.studentunion.report.domain.review.ReviewDecision;
import com.studentunion.report.domain.review.ReviewStatus;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 体验报告与其当前合规结论的乐观锁边界。公开资格只由人工决策建立。 */
@Table("report")
public final class Report extends AuditedAggregate {

    @Id
    private final UUID id;
    private final CityCode cityCode;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    private final ListingId listing;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_NULL)
    private final @Nullable AuthorId author;
    private final boolean anonymous;
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    private final ReportContent content;
    private final int evidenceCount;
    private boolean pinned;
    private boolean hasVerifiedEvidence;
    private boolean authorizedMediaBonus;
    private @Nullable Instant verifiedAt;
    private @Nullable String publicVerifierLabel;
    private ReviewStatus reviewStatus = ReviewStatus.PENDING_REVIEW;
    private ComplianceStatus complianceStatus = ComplianceStatus.PENDING;
    private @Nullable String rejectionReason;
    private @Nullable Instant publishedAt;
    @Transient
    private final List<Object> events = new ArrayList<>();

    @PersistenceCreator
    private Report(UUID id, CityCode cityCode, ListingId listing, @Nullable AuthorId author, boolean anonymous,
            ReportContent content, int evidenceCount) {
        this.id = Objects.requireNonNull(id, "报告标识");
        this.cityCode = Objects.requireNonNull(cityCode, "城市");
        this.listing = Objects.requireNonNull(listing, "关联档案");
        this.author = author;
        this.anonymous = anonymous || author == null;
        this.content = Objects.requireNonNull(content, "报告内容");
        if (evidenceCount < 0 || evidenceCount > ReportFormOptions.STANDARD.maxEvidenceCount()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "每篇报告最多提交九张凭证");
        }
        this.evidenceCount = evidenceCount;
    }

    /** 新报告始终待审。游客提交的报告以匿名形式展示。 */
    public static Report submit(CityCode city, UUID listingId, @Nullable UUID authorId, boolean anonymous,
            ReportContent content, int evidenceCount) {
        return new Report(UUID.randomUUID(), city, new ListingId(listingId),
                authorId == null ? null : new AuthorId(authorId),
                anonymous, content, evidenceCount);
    }

    /** 新投稿的展示编号来自本次已核对的档案，事件与凭证关联在同一事务内提交。 */
    public void recordSubmission(String displayCode, Instant now) {
        if (version() != null || !events.isEmpty()) {
            throw new ConflictException("仅首次投稿可登记待审事件");
        }
        events.add(new ReportSubmittedEvent(UUID.randomUUID(), id, listingId(), cityCode, displayCode,
                evidenceCount, anonymous, guestSubmission(), now));
    }

    /** 供同事务凭证认领与流水引用使用的稳定标识。 */
    public UUID id() {
        return id;
    }

    /** 返回报告关联的档案标识，供审核员定位原档案。 */
    public UUID listingId() {
        return listing.value();
    }

    /** 返回待审核内容；调用方负责校验读取者的对象权限。 */
    public ReportContent content() {
        return content;
    }

    /** 返回审核阶段，撤销合规后仍保留历史通过的事实。 */
    public ReviewStatus reviewStatus() {
        return reviewStatus;
    }

    /** 审核与运营审计以报告持久化的城市为准。 */
    public CityCode cityCode() {
        return cityCode;
    }

    /** 当前有效的合规结论，用于审核工作台复查。 */
    public ComplianceStatus complianceStatus() {
        return complianceStatus;
    }

    /** 是否以匿名形式展示，游客投稿始终为匿名。 */
    public boolean anonymous() {
        return anonymous;
    }

    /** 区分游客与匿名会员投稿，审核视图只需此标记。 */
    public boolean guestSubmission() {
        return author == null;
    }

    /** 当前仍有效的凭证核验结论，撤销合规会将其清除。 */
    public boolean hasVerifiedEvidence() {
        return hasVerifiedEvidence;
    }

    /** 审核人员是否单独确认了授权素材奖励资格。 */
    public boolean authorizedMediaBonus() {
        return authorizedMediaBonus;
    }

    /** 返回记录的核验时间，尚未核验时为空。 */
    public @Nullable Instant verifiedAt() {
        return verifiedAt;
    }

    /** 返回经授权的公开核验署名。 */
    public @Nullable String publicVerifierLabel() {
        return publicVerifierLabel;
    }

    /** 驳回反馈限作者和有权审核该报告的主体读取。 */
    public @Nullable String rejectionReason() {
        return rejectionReason;
    }

    /** 返回当前公开周期的起点，撤销合规后为空。 */
    public @Nullable Instant publishedAt() {
        return publishedAt;
    }

    /** 返回当前运营置顶标记。 */
    public boolean pinned() {
        return pinned;
    }

    /**
     * 调整仍具备公开资格的报告在 C 端列表中的优先级。
     * @throws ConflictException 报告待审、被驳回或已撤销合规
     */
    public void pin(boolean pinned) {
        if (!isPublic()) {
            throw new ConflictException("仅可调整已通过且合规有效报告的置顶状态");
        }
        this.pinned = pinned;
    }

    /** 判断本报告是否满足自身公开条件；查询仍须核实档案与城市可见性。 */
    public boolean isPublic() {
        return reviewStatus == ReviewStatus.APPROVED && complianceStatus == ComplianceStatus.VERIFIED;
    }

    /**
     * 通过待审报告并生成审核流水和奖励事件。凭证核验、素材奖励分别记载，公开署名须经授权。
     * @throws ConflictException 报告非待审、合规未确认或缺少可核验的凭证
     * @throws BusinessException 核验时间晚于决策时间或公开署名不符合展示要求
     */
    public ReportReviewEvent approve(UUID reviewerId, ReportApprovalDecision approval, Instant now) {
        requirePending();
        Instant verifiedAt = Objects.requireNonNullElse(approval.verifiedAt(), now);
        String displayLabel = approval.publicVerifierLabel();
        boolean evidenceVerified = approval.evidenceVerified();
        boolean authorizedMediaBonus = approval.authorizedMediaBonus();
        if (verifiedAt.isAfter(now) || displayLabel != null && (displayLabel.isBlank()
                || displayLabel.codePointCount(0, displayLabel.length()) > 80
                || displayLabel.codePoints().anyMatch(Character::isISOControl))) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "核验时间或公开署名无效");
        }
        if (!approval.complianceVerified() || evidenceVerified && evidenceCount == 0) {
            throw new ConflictException("审核通过须确认内容合法、已获发布授权且凭证结论与实际情况相符");
        }
        this.verifiedAt = verifiedAt;
        this.publicVerifierLabel = displayLabel == null ? null : displayLabel.strip();
        this.authorizedMediaBonus = authorizedMediaBonus;
        ReportReviewEvent decision = decision(reviewerId, ReviewDecision.APPROVE, evidenceVerified, null, now);
        reviewStatus = ReviewStatus.APPROVED;
        complianceStatus = ComplianceStatus.VERIFIED;
        publishedAt = now;
        hasVerifiedEvidence = evidenceVerified;
        events.add(decision);
        events.add(new ReportApprovedEvent(UUID.randomUUID(), now, id, cityCode, listing.value(),
                author == null ? null : author.value(), evidenceVerified, now, authorizedMediaBonus));
        return decision;
    }

    /**
     * 将原因保留给提交人，生成独立审核流水。
     * @throws ConflictException 报告已经离开待审状态
     * @throws BusinessException 驳回原因缺失或超长
     */
    public ReportReviewEvent reject(UUID reviewerId, String reason, Instant now) {
        requirePending();
        String feedback = requireReason(reason);
        ReportReviewEvent decision = decision(reviewerId, ReviewDecision.REJECT, false, feedback, now);
        reviewStatus = ReviewStatus.REJECTED;
        rejectionReason = feedback;
        events.add(decision);
        return decision;
    }

    /**
     * 内容违规或发布授权失效时立即停止公开。
     * @throws ConflictException 当前没有有效合规结论
     * @throws BusinessException 撤销原因缺失或超长
     */
    public ReportReviewEvent revokeCompliance(UUID reviewerId, String reason, Instant now) {
        if (!isPublic()) {
            throw new ConflictException("仅可撤销已通过报告的有效合规结论");
        }
        ReportReviewEvent decision = decision(reviewerId, ReviewDecision.REVOKE_COMPLIANCE, false,
                requireReason(reason), now);
        complianceStatus = ComplianceStatus.REVOKED;
        publishedAt = null;
        pinned = false;
        hasVerifiedEvidence = false;
        events.add(decision);
        return decision;
    }

    @DomainEvents
    List<Object> domainEvents() {
        return List.copyOf(events);
    }

    @AfterDomainEventPublication
    void clearEvents() {
        events.clear();
    }

    private ReportReviewEvent decision(UUID reviewerId, ReviewDecision decision, boolean verified,
            @Nullable String reason, Instant now) {
        return new ReportReviewEvent(UUID.randomUUID(), id, Objects.requireNonNull(reviewerId, "审核人"), decision,
                decision == ReviewDecision.APPROVE, verified, reason, Objects.requireNonNull(now, "审核时间"),
                decision == ReviewDecision.APPROVE && authorizedMediaBonus);
    }

    private void requirePending() {
        if (reviewStatus != ReviewStatus.PENDING_REVIEW) {
            throw new ConflictException("仅待审报告可以通过或驳回");
        }
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "审核说明须为 1 至 1000 字");
        }
        return reason.strip();
    }
}
