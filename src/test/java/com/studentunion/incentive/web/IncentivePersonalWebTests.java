package com.studentunion.incentive.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.incentive.application.activity.ActivityDetail;
import com.studentunion.incentive.application.activity.ActivityQueries;
import com.studentunion.incentive.application.personal.IncentiveSummary;
import com.studentunion.incentive.application.personal.PersonalIncentiveQueries;
import com.studentunion.incentive.application.ranking.view.DailyRankingView;
import com.studentunion.incentive.application.ranking.view.LeaderboardView;
import com.studentunion.incentive.application.ranking.SpeechRankingQueryService;
import com.studentunion.incentive.application.ranking.SpeechRankingProperties;
import com.studentunion.incentive.application.task.TaskService;
import com.studentunion.incentive.application.task.view.TaskView;
import com.studentunion.incentive.domain.badge.BadgeProgress;
import com.studentunion.incentive.domain.task.TaskStatus;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IncentivePersonalController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("会员个人激励接口")
class IncentivePersonalWebTests {
    private static final String ROOT = "/api/v1/me/incentives/";
    private final UUID owner = UUID.randomUUID();
    private final UUID task = UUID.randomUUID();
    private final LocalDate date = LocalDate.of(2026, 1, 2);
    @Autowired MockMvc mvc;
    @MockitoBean PersonalIncentiveQueries personal;
    @MockitoBean ActivityQueries activities;
    @MockitoBean SpeechRankingQueryService rankings;
    @MockitoBean TaskService tasks;
    @MockitoBean SpeechRankingProperties rankingRules;

    @ParameterizedTest
    @ValueSource(strings = {"summary", "badges", "points-ledger", "weekly-ranking", "leaderboard", "referral-rewards", "ranking-rewards",
            "activities", "activities/00000000-0000-0000-0000-000000000001", "tasks"})
    @DisplayName("激励查询均拒绝游客")
    void requiresAuthentication(String path) throws Exception {
        mvc.perform(get(ROOT + path)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("游客未携带 CSRF 发起会员写操作仍返回认证错误")
    void unauthenticatedWriteWithoutCsrf() throws Exception {
        mvc.perform(post(ROOT + "tasks/{id}/claim", task))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    @DisplayName("游客持有效 CSRF 也不能领取奖励")
    void guestCannotClaim() throws Exception {
        mvc.perform(withCsrf(post(ROOT + "tasks/{id}/claim", task))).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("汇总展示可用、冻结、总积分以及下一枚徽章的信誉差额")
    void summary() throws Exception {
        var next = new BadgeProgress("second", 2, "二级", "信誉徽章", 5, 3, "second", false);
        when(personal.summary(owner)).thenReturn(new IncentiveSummary(50, 20, 70, 2, 1, 4, null, next));

        mvc.perform(member(get(ROOT + "summary")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availablePoints").value(50))
                .andExpect(jsonPath("$.frozenPoints").value(20))
                .andExpect(jsonPath("$.totalPoints").value(70))
                .andExpect(jsonPath("$.nextBadge.requiredReputation").value(5))
                .andExpect(jsonPath("$.nextBadge.remainingReputation").value(3));
    }

    @Test
    @DisplayName("徽章页展示个人已解锁的基础徽章")
    void badges() throws Exception {
        when(personal.badges(owner)).thenReturn(List.of(
                new BadgeProgress("basic", 1, "基础", "全员默认解锁", 0, 0, "basic", true)));

        mvc.perform(member(get(ROOT + "badges")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].unlocked").value(true))
                .andExpect(jsonPath("$[0].remainingReputation").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"activities", "points-ledger"})
    @DisplayName("无活动或未发生积分变动时返回标准空分页")
    void emptyPages(String path) throws Exception {
        PageQuery first = PageQuery.of(0);
        when(activities.list(first)).thenReturn(new PageResult<>(List.of(), first, 0));
        when(personal.ledger(owner, first)).thenReturn(new PageResult<>(List.of(), first, 0));

        mvc.perform(member(get(ROOT + path)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.query.size").value(20));
    }

    @ParameterizedTest
    @ValueSource(strings = {"activities", "points-ledger"})
    @DisplayName("超过允许条数的个人分页返回统一校验错误")
    void invalidPage(String path) throws Exception {
        mvc.perform(member(get(ROOT + path)).param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("活动详情提供可见正文")
    void activity() throws Exception {
        UUID id = UUID.randomUUID();
        when(activities.detail(id)).thenReturn(new ActivityDetail(id, "活动", "简介", "活动正文", null,
                Instant.EPOCH, Instant.EPOCH.plusSeconds(3600)));

        mvc.perform(member(get(ROOT + "activities/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("活动正文"));
    }

    @Test
    @DisplayName("周榜当天未结算，未上榜用户的名次为空")
    void weeklyRanking() throws Exception {
        when(rankings.weekly(owner)).thenReturn(List.of(new DailyRankingView(date, null, 0, 0, "UNSETTLED")));

        mvc.perform(member(get(ROOT + "weekly-ranking")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].statDate").value(date.toString()))
                .andExpect(jsonPath("$[0].settlementStatus").value("UNSETTLED"))
                .andExpect(jsonPath("$[0].rankPosition").isEmpty());
    }

    @Test
    @DisplayName("发言榜展示空榜和本人绑定状态")
    void leaderboard() throws Exception {
        when(rankings.leaderboard(owner)).thenReturn(new LeaderboardView(date, List.of(), false, null, "每小时同步"));

        mvc.perform(member(get(ROOT + "leaderboard")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries").isEmpty())
                .andExpect(jsonPath("$.telegramBound").value(false));
    }

    @Test
    @DisplayName("无任务时返回空列表")
    void emptyTasks() throws Exception {
        when(tasks.list(owner)).thenReturn(List.of());

        mvc.perform(member(get(ROOT + "tasks"))).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        verify(tasks).list(owner);
    }

    @Test
    @DisplayName("会员领取使用已认证账号以及实际签发的 CSRF，返回已领取任务")
    void claim() throws Exception {
        when(tasks.claim(owner, task)).thenReturn(new TaskView(task, "T1", "完成任务", "描述", 1, 20, 1, 1,
                TaskStatus.CLAIMED, WebSliceTestConfig.NOW));

        mvc.perform(withCsrf(member(post(ROOT + "tasks/{id}/claim", task))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(task.toString()))
                .andExpect(jsonPath("$.status").value("CLAIMED"));
    }

    @Test
    @DisplayName("会员缺少 CSRF 时禁止领取")
    void missingCsrf() throws Exception {
        mvc.perform(member(post(ROOT + "tasks/{id}/claim", task))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("领取未完成的任务返回业务错误")
    void incompleteTask() throws Exception {
        when(tasks.claim(owner, task)).thenThrow(new BusinessException("任务尚未完成"));

        mvc.perform(withCsrf(member(post(ROOT + "tasks/{id}/claim", task))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BUSINESS_ERROR"));
    }

    @Test
    @DisplayName("重复领取已到账奖励返回状态冲突")
    void repeatedClaim() throws Exception {
        when(tasks.claim(owner, task)).thenThrow(new ConflictException("任务奖励已领取"));

        mvc.perform(withCsrf(member(post(ROOT + "tasks/{id}/claim", task))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    private MockHttpServletRequestBuilder member(MockHttpServletRequestBuilder request) {
        return request.with(user(owner.toString()).roles(ActorRole.MEMBER.roleName()));
    }

    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return request.cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue());
    }
}
