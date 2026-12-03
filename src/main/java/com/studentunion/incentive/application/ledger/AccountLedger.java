package com.studentunion.incentive.application.ledger;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.PointsStanding;
import com.studentunion.incentive.domain.account.IncentiveAccount;
import com.studentunion.incentive.domain.account.IncentiveAccountRepository;
import com.studentunion.incentive.domain.account.PointsEntryType;
import com.studentunion.incentive.domain.account.PostingReference;
import com.studentunion.incentive.domain.account.ReputationEventType;
import com.studentunion.incentive.infrastructure.ledger.IncentiveJournal;
import com.studentunion.shared.error.BusinessException;

/** 在用例现有事务中操作同一把会员行锁，余额、报告篇数和相应流水一起提交。 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class AccountLedger {
    private final IncentiveAccountRepository accounts;
    private final IncentiveJournal journal;

    AccountLedger(IncentiveAccountRepository accounts, IncentiveJournal journal) {
        this.accounts = accounts;
        this.journal = journal;
    }

    /** 锁覆盖从检查幂等键到更新余额的整个区间，也保护没有历史账户的新会员。 */
    public IncentiveAccount lock(UUID userId) {
        Optional<IncentiveAccount> existing = accounts.lock(userId);
        if (existing.isPresent()) {
            return existing.get();
        }
        journal.openIfAbsent(userId);
        return accounts.lock(userId).orElseThrow(() -> new IllegalStateException("已开户会员缺少账户行"));
    }

    /** 创建唯一积分分录，返回是否发生新记账；重投在校验剩余资金之前识别。 */
    public boolean postPoints(IncentiveAccount account, PointsEntryType type, long amount, PostingReference ref) {
        if (!journal.lockUnpostedKey(ref.key())) {
            return false;
        }
        appendPoints(account, type, amount, ref);
        return true;
    }

    /**
     * 竞拍只能使用已有余额。锁定存在的账户后再检查全局幂等键，未开户的重放同样返回成功。
     * @throws BusinessException 首次操作时不存在足够的可用或冻结积分
     */
    public void postAuction(UUID userId, PointsEntryType type, long amount, PostingReference ref) {
        if (journal.posted(ref.key())) {
            return;
        }
        Optional<IncentiveAccount> existing = accounts.lock(userId);
        if (!journal.lockUnpostedKey(ref.key())) {
            return;
        }
        IncentiveAccount account = existing.orElseThrow(() -> new BusinessException(
                type == PointsEntryType.AUCTION_FREEZE ? "可用积分不足" : "冻结积分不足"));
        appendPoints(account, type, amount, ref);
        save(account);
    }

    /** 未配置信誉加成或重复的事实跳过，积分流水与信誉流水分别使用独立业务键。 */
    public void postReputation(IncentiveAccount account, ReputationEventType type, long amount, PostingReference ref) {
        if (amount == 0 || !journal.lockUnpostedKey(ref.key())) {
            return;
        }
        long before = account.standing().reputationScore();
        account.rewardReputation(amount);
        PointsStanding after = account.standing();
        journal.appendReputation(after, type, amount, ref);
        // 跨过多个门槛时逐档入账，既有账户只领取本次新跨过的门槛。
        for (int threshold = 10; threshold <= 100 && threshold <= after.reputationScore(); threshold += 10) {
            if (before < threshold) {
                String key = "reputation-milestone:" + after.userId() + ":" + threshold;
                postPoints(account, PointsEntryType.REPUTATION_MILESTONE, threshold * 100L,
                        new PostingReference(key, after.userId(), ref.occurredAt()));
            }
        }
    }

    private void appendPoints(IncentiveAccount account, PointsEntryType type, long amount, PostingReference ref) {
        PointsStanding before = account.standing();
        type.apply(account, amount);
        journal.appendPoints(before, account.standing(), type, ref);
    }

    /** 用聚合版本保护本次写入，保存失败时调用事务撤销全部已追加流水。 */
    public void save(IncentiveAccount account) {
        accounts.save(account);
    }
}
