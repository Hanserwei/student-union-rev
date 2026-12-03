package com.studentunion.incentive.infrastructure.ranking;

import java.time.LocalDate;
import java.util.UUID;

/** 结算快照中的名次、计数与奖励，账号标识只用于内部关联。 */
public record SpeechRank(LocalDate statDate, UUID userId, int rankPosition, int messageCount, long rewardPoints) {}
