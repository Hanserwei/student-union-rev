package com.studentunion.incentive.application.ranking.view;

import java.time.Instant;
import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.infrastructure.ranking.SpeechRank;
import com.studentunion.shared.domain.PageResult;

/** 后台日榜快照。未结算时展示当前有效名次和零已发积分，人数覆盖全部分页。 */
public record AdminRankingDay(LocalDate statDate, boolean settled, @Nullable Instant settledAt,
        int participantCount, PageResult<SpeechRank> rankings) {}
