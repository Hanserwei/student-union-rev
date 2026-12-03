package com.studentunion.incentive.application.ledger;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.incentive.application.ledger.view.AdminAccountSnapshot;
import com.studentunion.incentive.application.ledger.view.ReputationEntry;
import com.studentunion.incentive.application.personal.view.PointsLedgerEntry;
import com.studentunion.incentive.infrastructure.ledger.AdminAccountReader;
import com.studentunion.incentive.infrastructure.personal.PersonalIncentiveReader;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

/** 管理端核账含历史账户，在同一 PostgreSQL 快照内取得分页计数与明细。 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminAccountQueries {
    private final AdminAccountReader accounts;
    private final PersonalIncentiveReader points;

    AdminAccountQueries(AdminAccountReader accounts, PersonalIncentiveReader points) {
        this.accounts = accounts;
        this.points = points;
    }

    /** 返回会员双账余额、审核通过数及版本；无账本时给出零值。 */
    public AdminAccountSnapshot account(UUID userId) {
        return accounts.snapshot(userId);
    }

    /** 返回目标会员的积分历史，包括竞拍担保资金去向。 */
    public PageResult<PointsLedgerEntry> points(UUID userId, PageQuery page) {
        return points.ledger(userId, page);
    }

    /** 返回目标会员的信誉变动历史。 */
    public PageResult<ReputationEntry> reputation(UUID userId, PageQuery page) {
        return accounts.reputation(userId, page);
    }
}
