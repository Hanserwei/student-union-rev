package com.studentunion.incentive.application.ranking.view;

import org.jspecify.annotations.Nullable;

/** 发言榜展示白名单，仅公开脱敏昵称、头像及当天成绩。 */
public record LeaderboardEntry(int rankPosition, int messageCount, String displayName, @Nullable String avatarUrl) {}
