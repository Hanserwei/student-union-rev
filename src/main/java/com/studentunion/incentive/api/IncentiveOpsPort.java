package com.studentunion.incentive.api;

import java.time.LocalDate;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 激励运营入口。可信采集方提交累计观测值，调账与日结仍由激励模块校验并记账。 */
public interface IncentiveOpsPort {

    /** 返回全站账户余额汇总、活动及任务数量和 UTC 日榜结算进度。 */
    IncentiveStatsSnapshot stats();

    /** 管理员核对同一时点的余额和最近五笔积分流水，尚未开户时返回零余额和空列表。 */
    IncentiveAccountSnapshot accountSnapshot(UUID userId);

    /**
     * 按全局幂等键订正一个会员的一本账，同键同义重试返回原分录和当时的余额。
     * @throws ForbiddenException 操作者没有管理员角色
     * @throws BusinessException 调账参数不合法或余额不足
     * @throws ResourceNotFoundException 首次记账时找不到目标会员
     * @throws ConflictException 幂等键已用于另一笔调账
     */
    ManualAdjustmentSnapshot adjustAccount(UUID userId, AccountAdjustmentCommand command, CurrentUser actor);

    /**
     * 管理员按用户名或昵称分页核对 UTC 日榜。关键词为空时查询全榜，筛选保留全榜名次和参榜人数。
     */
    RankingDaySnapshot rankingDay(LocalDate statDate, @Nullable String query, PageQuery page);

    /**
     * 按当前管理员身份补结已结束的 UTC 自然日，重试返回首次结算的时间与人数。
     *
     * @throws ConflictException 指定统计日尚未结束
     */
    RankingSettlementSnapshot settleRankingDay(LocalDate statDate);

    /**
     * 按当前管理员身份补结历史日榜，只有实际完成结算时记录本次原因。
     * @throws BusinessException 原因空白或超过 500 字
     * @throws ConflictException 统计日尚未结束
     */
    RankingSettlementSnapshot settleRankingDay(LocalDate statDate, String reason);
}
