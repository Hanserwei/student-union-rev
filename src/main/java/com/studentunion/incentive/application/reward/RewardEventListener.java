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

    /** 游客只登记消费；有效作者的积分、信誉与里程碑奖励共用同一账户行锁。 */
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
        long bonus = rules.reputationBonus(account.standing().reputationScore());
        ledger.postPoints(account, PointsEntryType.REPORT_BASE, rules.reportBasePoints(), ref("report-base:", event));
        if (bonus > 0) {
            ledger.postPoints(account, PointsEntryType.REPORT_REPUTATION_BONUS, bonus, ref("report-reputation-bonus:", event));
        }
        if (event.authorizedMediaBonus()) {
            ledger.postPoints(account, PointsEntryType.REPORT_MEDIA_BONUS, rules.authorizedMediaPoints(), ref("report-media:", event));
        }
        if (event.hasVerifiedEvidence()) {
            ledger.postReputation(account, ReputationEventType.REPORT_EVIDENCE_VERIFIED,
                    rules.verifiedReportReputation(), ref("reputation:report-evidence:", event));
        }
        account.countApprovedReport();
        ledger.save(account);
    }

    private static PostingReference ref(String prefix, ReportApprovedEvent event) {
        return new PostingReference(prefix + event.reportId(), event.reportId(), event.occurredAt());
    }
}
