package com.studentunion.incentive.application.ranking;

import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.incentive.application.ranking.view.LeaderboardEntry;

/** 当前仍有参榜资格的会员及其稳定名次。 */
record RankedSpeaker(PublicAuthorSummary author, int rankPosition, int messageCount) {

    LeaderboardEntry display() {
        return new LeaderboardEntry(rankPosition, messageCount, author.maskedDisplayName(),
                author.avatarUrl() == null ? null : author.avatarUrl().value());
    }
}
