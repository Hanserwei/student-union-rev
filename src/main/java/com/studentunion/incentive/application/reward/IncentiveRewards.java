package com.studentunion.incentive.application.reward;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.ledger.AccountLedger;
import com.studentunion.incentive.domain.account.IncentiveAccount;
import com.studentunion.incentive.domain.account.PointsEntryType;
import com.studentunion.incentive.domain.account.PostingReference;
import com.studentunion.incentive.domain.account.ReputationEventType;

/** 日榜结算与任务领取共享的发奖入口，沿用调用方事务以免业务状态与金额分开提交。 */
@Service
@Transactional
public class IncentiveRewards {
    private final AccountLedger ledger;
    private final Clock clock;

    IncentiveRewards(AccountLedger ledger, Clock clock) {
        this.ledger = ledger;
        this.clock = clock;
    }

    /** 兑现会员在 UTC 统计日的名次；无奖励的名次只需结算榜单状态。 */
    public void grantSpeechRanking(UUID userId, LocalDate statDate, long points) {
        if (points == 0) {
            return;
        }
        IncentiveAccount account = ledger.lock(userId);
        var ref = new PostingReference("speech-rank:" + statDate + ":" + userId, userId, clock.instant());
        if (ledger.postPoints(account, PointsEntryType.SPEECH_RANKING_REWARD, points, ref)) {
            ledger.save(account);
        }
    }

    /** 每人每个任务最多领取一组积分及信誉；两种奖励任一分录写入失败时一起回滚。 */
    public void grantTask(UUID userId, UUID taskId, long points, long reputation) {
        IncentiveAccount account = ledger.lock(userId);
        String key = "task:" + taskId + ":" + userId;
        Instant now = clock.instant();
        if (points != 0) {
            ledger.postPoints(account, PointsEntryType.TASK_REWARD, points, new PostingReference(key, taskId, now));
        }
        ledger.postReputation(account, ReputationEventType.TASK_REWARD, reputation,
                new PostingReference("reputation:" + key, taskId, now));
        ledger.save(account);
    }
}
