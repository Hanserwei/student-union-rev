package com.studentunion.incentive.application.personal;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.personal.view.PointsLedgerEntry;
import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.incentive.PointsStanding;
import com.studentunion.incentive.domain.badge.BadgeProgress;
import com.studentunion.incentive.infrastructure.personal.PersonalIncentiveReader;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

/** 用同一数据库快照计算余额与徽章进度，避免并发入账引起页内数据不一致。 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class PersonalIncentiveQueries {
    private final PointsAccountPort accounts;
    private final PersonalIncentiveReader reader;

    PersonalIncentiveQueries(PointsAccountPort accounts, PersonalIncentiveReader reader) {
        this.accounts = accounts;
        this.reader = reader;
    }

    /** 包括尚未产生账本的会员，零信誉可解锁基础徽章。 */
    public IncentiveSummary summary(UUID owner) {
        PointsStanding balance = accounts.getStanding(owner);
        return IncentiveSummary.from(balance, progress(balance));
    }

    /** 返回按等级递增的启用徽章，包括尚未解锁的等级。 */
    public List<BadgeProgress> badges(UUID owner) {
        return progress(accounts.getStanding(owner));
    }

    private List<BadgeProgress> progress(PointsStanding balance) {
        return reader.badges().stream().map(badge -> badge.progressAt(balance.reputationScore())).toList();
    }

    /** 返回目前已实际入账的邀请积分，等待事件投递的邀请不计入。 */
    public ReferralRewardSummary referralRewards(UUID owner) {
        return new ReferralRewardSummary(reader.referralPoints(owner));
    }

    /** 查询认证会员的积分流水，空账户返回标准空分页。 */
    public PageResult<PointsLedgerEntry> ledger(UUID owner, PageQuery page) {
        return reader.ledger(owner, page);
    }
}
