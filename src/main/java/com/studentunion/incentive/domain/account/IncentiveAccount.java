package com.studentunion.incentive.domain.account;

import java.util.Objects;
import java.util.UUID;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import com.studentunion.incentive.PointsStanding;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.jdbc.AuditedAggregate;

/** 按会员串行修改的双账本余额。信誉与积分独立，冻结与返还只在两种积分余额之间转移。 */
@Table("incentive_account")
public final class IncentiveAccount extends AuditedAggregate {

    @Id private final UUID userId;
    private long availablePoints;
    private long frozenPoints;
    private long reputationScore;
    private int approvedReportCount;

    IncentiveAccount(UUID userId, long availablePoints, long frozenPoints, long reputationScore, int approvedReportCount) {
        this.userId = Objects.requireNonNull(userId, "会员标识不能为空");
        if (availablePoints < 0 || frozenPoints < 0 || reputationScore < 0 || approvedReportCount < 0) {
            throw new IllegalArgumentException("账户余额和通过篇数不能为负数");
        }
        Math.addExact(availablePoints, frozenPoints);
        this.availablePoints = availablePoints;
        this.frozenPoints = frozenPoints;
        this.reputationScore = reputationScore;
        this.approvedReportCount = approvedReportCount;
    }

    /** 取得不可变快照，供流水记录计算本次变动前后差额。 */
    public PointsStanding standing() {
        return new PointsStanding(userId, availablePoints, frozenPoints, reputationScore);
    }

    /** 增加已兑现的可用积分；规则值为零时账户保持原值。 */
    public void rewardPoints(long amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("奖励积分不能为负数");
        }
        // 汇总余额也必须能用 BIGINT 表示，否则冻结后的大额奖励会使个人中心溢出。
        Math.addExact(availablePoints + frozenPoints, amount);
        availablePoints += amount;
    }

    /** 独立增加信誉，仅由已核验报告或任务规则触发。 */
    public void rewardReputation(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("信誉加成必须为正数");
        }
        reputationScore = Math.addExact(reputationScore, amount);
    }

    /**
     * 增记可用积分，保留日后将全部冻结担保退回可用余额的空间。
     * @throws BusinessException 金额非正或入账后总积分超过 BIGINT 上限
     */
    public void creditAvailablePoints(long amount) {
        requireCreditCapacity(amount, availablePoints + frozenPoints);
        availablePoints += amount;
    }

    /**
     * 从当前可用积分扣减，竞拍冻结担保只可由对应场次释放或核销。
     * @throws BusinessException 金额非正或可用积分不足
     */
    public void debitAvailablePoints(long amount) {
        requireFunds(amount, availablePoints, "可用积分不足");
        availablePoints -= amount;
    }

    /**
     * 订正信誉余额。人工信誉变更仅影响本账，奖励另行入账。
     * @throws BusinessException 金额非正或入账后信誉溢出
     */
    public void creditReputation(long amount) {
        requireCreditCapacity(amount, reputationScore);
        reputationScore += amount;
    }

    /**
     * 订正已入账的信誉。
     * @throws BusinessException 金额非正或信誉余额不足
     */
    public void debitReputation(long amount) {
        requireFunds(amount, reputationScore, "信誉余额不足");
        reputationScore -= amount;
    }

    private static void requireCreditCapacity(long amount, long balance) {
        if (amount <= 0 || amount > Long.MAX_VALUE - balance) {
            throw new BusinessException("入账金额必须为正数且变动后余额不能溢出");
        }
    }

    /** 登记一篇首次通过的报告，返回包含该篇在内的累计篇数以匹配里程碑。 */
    public int countApprovedReport() {
        approvedReportCount = Math.incrementExact(approvedReportCount);
        return approvedReportCount;
    }

    /**
     * 以可用积分担保竞拍差额。
     * @throws BusinessException 金额非正或可用积分不足，余额保持原值
     */
    public void freeze(long amount) {
        requireFunds(amount, availablePoints, "可用积分不足");
        frozenPoints = Math.addExact(frozenPoints, amount);
        availablePoints -= amount;
    }

    /**
     * 落标时释放该场次的担保。
     * @throws BusinessException 金额非正或冻结余额不足，余额保持原值
     */
    public void refund(long amount) {
        requireFunds(amount, frozenPoints, "冻结积分不足");
        availablePoints = Math.addExact(availablePoints, amount);
        frozenPoints -= amount;
    }

    /**
     * 中标时核销冻结积分，可用余额不受影响。
     * @throws BusinessException 金额非正或冻结余额不足，余额保持原值
     */
    public void settle(long amount) {
        requireFunds(amount, frozenPoints, "冻结积分不足");
        frozenPoints -= amount;
    }

    private static void requireFunds(long amount, long balance, String insufficient) {
        if (amount <= 0) {
            throw new BusinessException("变动金额必须为正数");
        }
        if (balance < amount) {
            throw new BusinessException(insufficient);
        }
    }
}
