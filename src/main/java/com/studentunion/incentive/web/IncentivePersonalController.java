package com.studentunion.incentive.web;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.activity.ActivityCard;
import com.studentunion.incentive.application.activity.ActivityDetail;
import com.studentunion.incentive.application.activity.ActivityQueries;
import com.studentunion.incentive.application.personal.IncentiveSummary;
import com.studentunion.incentive.application.personal.ReferralRewardSummary;
import com.studentunion.incentive.application.ranking.SpeechRankingProperties;
import com.studentunion.incentive.application.ranking.view.RankingRewardTier;
import com.studentunion.incentive.application.personal.PersonalIncentiveQueries;
import com.studentunion.incentive.application.personal.view.PointsLedgerEntry;
import com.studentunion.incentive.application.ranking.view.DailyRankingView;
import com.studentunion.incentive.application.ranking.view.LeaderboardView;
import com.studentunion.incentive.application.ranking.SpeechRankingQueryService;
import com.studentunion.incentive.application.task.TaskService;
import com.studentunion.incentive.application.task.view.TaskView;
import com.studentunion.incentive.domain.badge.BadgeProgress;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.PageParameters;

/** 会员激励入口，个人范围固定为当前已验证主体。 */
@RestController
@RequestMapping("/api/v1/me/incentives")
class IncentivePersonalController {
    private final CurrentUserResolver currentUser;
    private final PersonalIncentiveQueries personal;
    private final SpeechRankingQueryService rankings;
    private final ActivityQueries activities;
    private final TaskService tasks;
    private final SpeechRankingProperties rankingRules;

    IncentivePersonalController(CurrentUserResolver currentUser, PersonalIncentiveQueries personal,
            SpeechRankingQueryService rankings, ActivityQueries activities, TaskService tasks, SpeechRankingProperties rankingRules) {
        this.currentUser = currentUser;
        this.personal = personal;
        this.rankings = rankings;
        this.activities = activities;
        this.tasks = tasks;
        this.rankingRules = rankingRules;
    }

    @GetMapping("/summary")
    IncentiveSummary summary() {
        return personal.summary(owner());
    }

    @GetMapping("/badges")
    List<BadgeProgress> badges() {
        return personal.badges(owner());
    }

    @GetMapping("/points-ledger")
    PageResult<PointsLedgerEntry> ledger(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return personal.ledger(owner(), PageParameters.of(page, size));
    }

    @GetMapping("/referral-rewards")
    ReferralRewardSummary referralRewards() {
        return personal.referralRewards(owner());
    }

    @GetMapping("/ranking-rewards")
    List<RankingRewardTier> rankingRewards() {
        return rankingRules.tiers();
    }

    @GetMapping("/weekly-ranking")
    List<DailyRankingView> weekly() {
        return rankings.weekly(owner());
    }

    @GetMapping("/leaderboard")
    LeaderboardView leaderboard() {
        return rankings.leaderboard(owner());
    }

    @GetMapping("/activities")
    PageResult<ActivityCard> activities(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return activities.list(PageParameters.of(page, size));
    }

    @GetMapping("/activities/{activityId}")
    ActivityDetail activity(@PathVariable UUID activityId) {
        return activities.detail(activityId);
    }

    @GetMapping("/tasks")
    List<TaskView> tasks() {
        return tasks.list(owner());
    }

    @PostMapping("/tasks/{taskId}/claim")
    TaskView claim(@PathVariable UUID taskId) {
        return tasks.claim(owner(), taskId);
    }

    private UUID owner() {
        return UUID.fromString(Objects.requireNonNull(currentUser.resolve().principalId()));
    }
}
