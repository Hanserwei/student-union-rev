package com.studentunion.incentive.infrastructure.ranking;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 结算快照中的名次、计数与奖励，账号标识只用于内部关联。
 *
 * @param statDate 发言统计所属的 UTC 自然日
 * @param userId 该 UTC 日内被统计发言的站内会员标识
 * @param rankPosition 会员在该统计日的名次，从一开始，同发言数按会员标识升序决定
 * @param messageCount 会员在该 UTC 自然日内累计的非负发言条数
 * @param rewardPoints 该会员本日排名已结算的整数积分奖励，实时管理榜暂记零
 */
public record SpeechRank(
        LocalDate statDate,
        UUID userId,
        int rankPosition,
        int messageCount,
        long rewardPoints) {}
