package com.studentunion.incentive.application.ledger;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.identity.UserProfileLookup;
import com.studentunion.incentive.PointsStanding;
import com.studentunion.incentive.application.IncentiveAudit;
import com.studentunion.incentive.application.ledger.view.AdjustmentReceipt;
import com.studentunion.incentive.domain.account.IncentiveAccount;
import com.studentunion.incentive.domain.account.PointsEntryType;
import com.studentunion.incentive.domain.account.PostingReference;
import com.studentunion.incentive.domain.account.ReputationEventType;
import com.studentunion.incentive.domain.adjustment.AdjustmentDirection;
import com.studentunion.incentive.domain.adjustment.AdjustmentKind;
import com.studentunion.incentive.domain.adjustment.ManualAdjustment;
import com.studentunion.incentive.infrastructure.ledger.AdminAccountReader;
import com.studentunion.incentive.infrastructure.ledger.IncentiveJournal;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 人工订正、不可变分录及操作审计共享事务，任一环节失败均可用相同业务键重试。 */
@Service
public class ManualAdjustmentService {
    private final AccountLedger ledger;
    private final IncentiveJournal journal;
    private final AdminAccountReader reader;
    private final UserProfileLookup profiles;
    private final AdminAuditRecorder audit;
    private final Clock clock;

    ManualAdjustmentService(AccountLedger ledger, IncentiveJournal journal, AdminAccountReader reader,
            UserProfileLookup profiles, AdminAuditRecorder audit, Clock clock) {
        this.ledger = ledger;
        this.journal = journal;
        this.reader = reader;
        this.profiles = profiles;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * 允许对停用账号处理争议账目；重试直接取回原分录的回执。
     * @throws ResourceNotFoundException 新记账时目标账号不存在
     * @throws ConflictException 已入账的幂等键与指令不匹配
     */
    @Transactional
    public AdjustmentReceipt adjust(UUID userId, ManualAdjustment command, CurrentUser actor) {
        String key = command.journalKey();
        if (journal.posted(key)) {
            return replay(userId, command);
        }
        if (!profiles.accountExists(userId)) {
            throw new ResourceNotFoundException("目标会员不存在");
        }
        // 与自动奖励及竞拍保持相同锁序，开户、不同目标并发误用同一键也只会产生一条分录。
        IncentiveAccount account = ledger.lock(userId);
        if (!journal.lockUnpostedKey(key)) {
            return replay(userId, command);
        }
        PostingReference ref = new PostingReference(key, userId, clock.instant());
        AdjustmentReceipt receipt = append(account, ref, command);
        ledger.save(account);
        audit.record(actor, IncentiveAudit.ADJUST, userId.toString(), null, command.reason(),
                Map.of("adjustmentKind", command.kind().name(), "direction", command.direction().name(),
                        "amount", command.amount(), "ledgerEntryId", receipt.ledgerEntryId()));
        return receipt;
    }

    private AdjustmentReceipt replay(UUID userId, ManualAdjustment command) {
        AdjustmentReceipt stored = reader.postedReceipt(command.journalKey());
        stored.requireMatch(userId, command);
        return stored;
    }

    /** 以聚合保存的实际余额计算回执；人工信誉变更绕开业务奖励流程，避免附带发放里程碑积分。 */
    private AdjustmentReceipt append(IncentiveAccount account, PostingReference ref, ManualAdjustment command) {
        PointsStanding before = account.standing();
        boolean credit = command.direction() == AdjustmentDirection.CREDIT;
        String description = "管理员调账：" + command.reason();
        if (command.kind() == AdjustmentKind.POINTS) {
            PointsEntryType type = credit ? PointsEntryType.MANUAL_CREDIT : PointsEntryType.MANUAL_DEBIT;
            type.apply(account, command.amount());
            PointsStanding after = account.standing();
            UUID id = journal.appendPoints(before, after, type, ref, description);
            return new AdjustmentReceipt(id, before.userId(), command.kind(), command.direction(), command.amount(),
                    before.availablePoints(), after.availablePoints());
        }
        if (credit) {
            account.creditReputation(command.amount());
        } else {
            account.debitReputation(command.amount());
        }
        ReputationEventType type = credit ? ReputationEventType.MANUAL_CREDIT : ReputationEventType.MANUAL_DEBIT;
        PointsStanding after = account.standing();
        UUID id = journal.appendReputation(after, type, after.reputationScore() - before.reputationScore(),
                ref, description);
        return new AdjustmentReceipt(id, before.userId(), command.kind(), command.direction(), command.amount(),
                before.reputationScore(), after.reputationScore());
    }
}
