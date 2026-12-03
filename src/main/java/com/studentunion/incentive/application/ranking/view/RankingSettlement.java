package com.studentunion.incentive.application.ranking.view;

import java.time.Instant;
import java.time.LocalDate;

/** 手动日结回执，重复请求沿用首次的时间和实际结算人数。 */
public record RankingSettlement(LocalDate statDate, boolean alreadySettled, Instant settledAt, int settledCount) {}
