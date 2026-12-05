package com.studentunion.incentive.application.ranking.view;

import org.jspecify.annotations.Nullable;

/**
 * 发言榜展示白名单，仅公开脱敏昵称、头像及当天成绩。
 *
 * @param rankPosition 会员在该统计日的名次，从一开始，同发言数按会员标识升序决定
 * @param messageCount 会员在该 UTC 自然日内累计的非负发言条数
 * @param displayName 榜单展示的脱敏昵称，来自会员的公开资料
 * @param avatarUrl 会员选用的公开头像地址，未设置头像时为空
 */
public record LeaderboardEntry(
        int rankPosition,
        int messageCount,
        String displayName,
        @Nullable String avatarUrl) {}
