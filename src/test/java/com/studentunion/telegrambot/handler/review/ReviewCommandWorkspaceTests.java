package com.studentunion.telegrambot.handler.review;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.catalog.api.CatalogReviewStatsSnapshot;
import com.studentunion.report.api.ReportReviewStatsSnapshot;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramText;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("审核城市和待办队列")
class ReviewCommandWorkspaceTests extends ReviewCommandFixture {

    @Test
    @DisplayName("多城默认进入首个授权城市，可切换至其他授权城市")
    void selectsFromCurrentGrants() {
        when(authorization.grantedCities(operator.actor())).thenReturn(Set.of(CQ, CD));
        stats();

        command("/review");

        click("切换城市 · cd");
        assertThat(buttons()).extracting(InlineKeyboardButton::text).containsExactly("cd", "cq", "← 返回首页");
        click("cd");
        assertThat(buttons()).extracting(InlineKeyboardButton::text).contains("● 待审报告 (7)", "待核验档案 (3)");
    }

    @Test
    @DisplayName("城市授权为空时不能查询任何待办")
    void requiresAtLeastOneCity() {
        when(authorization.grantedCities(operator.actor())).thenReturn(Set.of());

        assertThatThrownBy(() -> command("/review")).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(reports, catalog, callbacks, api);
    }

    @Test
    @DisplayName("显式城市越权在查询统计之前拦截")
    void refusesForeignCity() {
        doThrow(new ForbiddenException("无权审核")).when(authorization).requireReview(operator.actor(), CQ);

        assertThatThrownBy(() -> command("/review cq")).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(reports, catalog, callbacks, api);
    }

    @Test
    @DisplayName("旧按钮在撤回分城后不能打开队列")
    void rechecksGrantOnClick() {
        stats();
        command("/review");
        doThrow(new ForbiddenException("授权已撤回")).when(authorization).requireReview(operator.actor(), CD);

        assertThatThrownBy(() -> click("● 待审报告 (7)")).isInstanceOf(ForbiddenException.class);
        verify(reports).reviewStats(operator.actor(), CD);
        verify(reports).pendingQueue(operator.actor(), CD, PageQuery.of(0, 5));
        verifyNoMoreInteractions(reports);
    }

    @Test
    @DisplayName("按标识查询不会向未授权城市探查报告")
    void onlySearchesGrantedCities() {
        when(reports.reviewDetail(operator.actor(), CD, REPORT)).thenThrow(new ResourceNotFoundException("不在本城"));

        assertThatThrownBy(() -> command("/report " + REPORT)).isInstanceOf(ResourceNotFoundException.class);
        verify(reports).reviewDetail(operator.actor(), CD, REPORT);
        verifyNoMoreInteractions(reports);
        verifyNoInteractions(callbacks, api);
    }

    @Test
    @DisplayName("单城直达，报告下一页保持城市并按最新摘要版本签发按钮")
    void followsReportPage() {
        stats();
        pendingReport();
        when(reports.pendingQueue(operator.actor(), CD, PageQuery.of(0, 5)))
                .thenReturn(new PageResult<>(List.of(queueItem()), PageQuery.of(0, 5), 6));
        when(reports.pendingQueue(operator.actor(), CD, PageQuery.of(1, 5)))
                .thenReturn(new PageResult<>(List.of(queueItem()), PageQuery.of(1, 5), 6));

        command("/review");
        click("● 待审报告 (7)");
        TelegramText page = click("下一页");

        assertThat(page.text()).contains("第 2 页");
        assertThat(buttons()).extracting(InlineKeyboardButton::text).contains("上一页").doesNotContain("下一页");
        assertThat(click(buttons().get(2).text()).text()).contains(SUBMITTED.toString(), "环境舒适", "版本 9");
        assertThat(action("驳回报告").expectedVersion()).isEqualTo(9);
    }

    @Test
    @DisplayName("档案列表按钮读取同城队列并能返回工作台")
    void opensListingQueue() {
        stats();
        PageQuery query = PageQuery.of(0, 5);
        when(catalog.reviewQueue(operator.actor(), CD, query)).thenReturn(pendingListings(query));

        command("/review cd");
        click("待核验档案 (3)");

        assertThat(buttons()).extracting(InlineKeyboardButton::text).contains("A12 · 小雪", "● 待核验档案 (3)");
        assertThat(click("待审报告 (7)").text()).contains("审核中心");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/review bad city", "/report", "/report 1-2-3-4-5", "/listing_review 1234"})
    @DisplayName("命令参数错误提示用法，不触发查询")
    void rejectsMalformedCommands(String input) {
        assertThatThrownBy(() -> command(input)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(reports, catalog, callbacks, api);
    }

    private void stats() {
        PageQuery page = PageQuery.of(0, 5);
        when(reports.pendingQueue(operator.actor(), CD, page)).thenReturn(new PageResult<>(List.of(), page, 0));
        when(reports.reviewStats(operator.actor(), CD)).thenReturn(new ReportReviewStatsSnapshot(7, 1, 2, 0));
        when(catalog.reviewStats(operator.actor(), CD)).thenReturn(new CatalogReviewStatsSnapshot(3, 0, 0));
    }
}
