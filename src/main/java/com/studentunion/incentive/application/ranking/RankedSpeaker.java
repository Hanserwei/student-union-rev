package com.studentunion.incentive.application.ranking;

import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.incentive.application.ranking.view.LeaderboardEntry;

/**
 * 当前仍有参榜资格的会员及其稳定名次。
 *
 * @param author 参榜会员的公开资料，用于生成脱敏昵称和头像
 * @param rankPosition 会员在该统计日的名次，从一开始，同发言数按会员标识升序决定
 * @param messageCount 会员在该 UTC 自然日内累计的非负发言条数
 */
record RankedSpeaker(
        PublicAuthorSummary author,
        int rankPosition,
        int messageCount) {

    LeaderboardEntry display() {
        return new LeaderboardEntry(rankPosition, messageCount, author.maskedDisplayName(),
                author.avatarUrl() == null ? null : author.avatarUrl().value());
    }
}
