package com.studentunion.incentive.application.reward;

import java.time.Clock;
import java.util.UUID;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.studentunion.identity.ReferralQualifiedEvent;
import com.studentunion.incentive.application.ledger.AccountLedger;
import com.studentunion.incentive.domain.account.IncentiveAccount;
import com.studentunion.incentive.domain.account.PointsEntryType;
import com.studentunion.incentive.domain.account.PostingReference;
import com.studentunion.incentive.domain.account.ReputationEventType;
import com.studentunion.incentive.infrastructure.ledger.IncentiveJournal;
import com.studentunion.report.ReportApprovedEvent;

/** 去重、锁账户、入双账与更新篇数同生共灭，避免事件重投或更换消息标识导致重复兑现。 */
@Component
class RewardEventListener {
    static final String REFERRAL_CONSUMER = "incentive.referral-qualified";
    static final String REPORT_CONSUMER = "incentive.report-approved";

    private final IncentiveJournal journal;
    private final AccountLedger ledger;
    private final IncentiveRewardProperties rules;
    private final Clock clock;

    RewardEventListener(IncentiveJournal journal, AccountLedger ledger, IncentiveRewardProperties rules, Clock clock) {
        this.journal = journal;
        this.ledger = ledger;
        this.rules = rules;
        this.clock = clock;
    }

    /** 唯一邀请归因只记入邀请人账户。 */
    @ApplicationModuleListener(id = REFERRAL_CONSUMER)
    public void onReferral(ReferralQualifiedEvent event) {
        if (!journal.consume(REFERRAL_CONSUMER, event.eventId(), event.referralId(), clock.instant())) {
            return;
        }
        IncentiveAccount account = ledger.lock(event.inviterUserId());
        var ref = new PostingReference("referral:" + event.referralId(), event.referralId(), event.occurredAt());
        ledger.postPoints(account, PointsEntryType.REFERRAL_REWARD, rules.referralPoints(), ref);
        ledger.save(account);
    }

    /** 游客只登记消费；有效作者的基础、核验与篇数里程碑奖励共用同一账户行锁。 */
    @ApplicationModuleListener(id = REPORT_CONSUMER)
    public void onApproval(ReportApprovedEvent event) {
        if (!journal.consume(REPORT_CONSUMER, event.eventId(), event.reportId(), clock.instant())) {
            return;
        }
        UUID author = event.authorUserId();
        if (author == null) {
            return;
        }
        IncentiveAccount account = ledger.lock(author);
        grantReportComponent(account, event, "report-base:", PointsEntryType.REPORT_BASE, rules.reportBasePoints(),
                ReputationEventType.REPORT_APPROVED, rules.reportBaseReputation());
        if (event.hasVerifiedEvidence()) {
            grantReportComponent(account, event, "report-evidence:", PointsEntryType.REPORT_EVIDENCE_BONUS,
                    rules.evidencePoints(), ReputationEventType.REPORT_EVIDENCE_VERIFIED, rules.evidenceReputation());
        }

        int count = account.countApprovedReport();
        long bonus = rules.milestones().getOrDefault(count, 0L);
        if (bonus > 0) {
            var milestone = new PostingReference("report-milestone:" + author + ":" + count, event.reportId(), event.occurredAt());
            ledger.postPoints(account, PointsEntryType.REPORT_MILESTONE_BONUS, bonus, milestone);
        }
        ledger.save(account);
    }

    private void grantReportComponent(IncentiveAccount account, ReportApprovedEvent event, String prefix,
            PointsEntryType pointType, long points, ReputationEventType reputationType, long reputation) {
        String key = prefix + event.reportId();
        ledger.postPoints(account, pointType, points, new PostingReference(key, event.reportId(), event.occurredAt()));
        ledger.postReputation(account, reputationType, reputation,
                new PostingReference("reputation:" + key, event.reportId(), event.occurredAt()));
    }
}
