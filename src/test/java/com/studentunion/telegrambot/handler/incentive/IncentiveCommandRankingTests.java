package com.studentunion.telegrambot.handler.incentive;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.incentive.api.RankingDaySnapshot;
import com.studentunion.incentive.api.RankingEntrySnapshot;
import com.studentunion.incentive.api.RankingSettlementSnapshot;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.state.BotCallbackAction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("发言日榜与补结")
class IncentiveCommandRankingTests extends IncentiveCommandFixture {
    private static final LocalDate TODAY = LocalDate.parse("2026-05-02");
    private static final LocalDate PAST = TODAY.minusDays(1);
    private static final PageQuery TOP_TEN = PageQuery.of(0, 10);

    @Test
    @DisplayName("省略日期按 UTC 今日取前十，展示全榜人数且不可补结")
    void defaultsToUtcDay() {
        List<RankingEntrySnapshot> top = IntStream.rangeClosed(1, 10)
                .mapToObj(rank -> new RankingEntrySnapshot(UUID.randomUUID(), "member" + rank, rank, 100 - rank, 0))
                .toList();
        var day = new RankingDaySnapshot(TODAY, false, null, 80, new PageResult<>(top, TOP_TEN, 80));
        when(incentives.rankingDay(TODAY, null, TOP_TEN)).thenReturn(day);

        handler.handleCommand(command("rank", ""));

        assertThat(card().text())
                .contains("<code>2026-05-02</code> UTC", "今日实时榜", "80 人", "1. <code>member1</code> · 99 条",
                        "10. <code>member10</code> · 90 条")
                .doesNotContain("奖励");
        assertThat(buttons()).extracting(button -> button.text()).contains("↻ 刷新", "← 返回首页").doesNotContain("✅ 补结日榜");
    }

    @Test
    @DisplayName("已结算历史日显示实际奖励，缺失用户名时显示站内标识")
    void showsSettledRank() {
        when(incentives.rankingDay(PAST, null, TOP_TEN)).thenReturn(settledDay());

        handler.handleCommand(command("rank", PAST.toString()));

        assertThat(card().text()).contains("日终榜", "已结算", MEMBER.toString(), "35 条", "奖励 100 积分");
        assertThat(buttons()).extracting(button -> button.text()).contains("↻ 刷新", "← 返回首页").doesNotContain("✅ 补结日榜");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("历史空榜也要二次确认，按原统计日补结并区分首次结算和并发重放")
    void confirmsSettlement(boolean alreadySettled) {
        when(incentives.rankingDay(PAST, null, TOP_TEN)).thenReturn(unsettledDay());
        when(incentives.settleRankingDay(PAST, "日结补发"))
                .thenReturn(new RankingSettlementSnapshot(PAST, alreadySettled, NOW, 0));
        handler.handleCommand(command("rank", PAST.toString()));
        BotCallbackAction review = action("✅ 补结日榜");
        assertThat(handler.callbackActions()).contains(review.actionType());

        handler.handleCallback(click(review));

        verify(incentives, never()).settleRankingDay(any(), any());
        handler.handleConversation(reply("日结补发"));

        assertThat(card().text()).doesNotContain("日结补发").contains("确认补结", "2026-05-01", "0 人", "不再接受");
        verify(incentives, never()).settleRankingDay(any(), any());
        BotCallbackAction confirm = action("确认执行");
        assertThat(handler.callbackActions()).contains(confirm.actionType());
        handler.handleCallback(click(confirm));

        verify(incentives).settleRankingDay(PAST, "日结补发");
        ArgumentCaptor<TelegramText> receipt = ArgumentCaptor.forClass(TelegramText.class);
        verify(api, org.mockito.Mockito.times(3)).editMessageText(any(), receipt.capture());
        assertThat(receipt.getValue().text()).contains(alreadySettled ? "未重复发奖" : "补结完成");
        assertThat(receipt.getValue().replyMarkup().inlineKeyboard().getFirst().getFirst().text()).isEqualTo("← 返回首页");
    }

    @Test
    @DisplayName("查询后调度器提前结算，旧补结按钮不再签发最终确认")
    void schedulerSettledBeforeReview() {
        when(incentives.rankingDay(PAST, null, TOP_TEN)).thenReturn(unsettledDay(), settledDay());
        handler.handleCommand(command("rank", PAST.toString()));

        handler.handleCallback(click(action("✅ 补结日榜")));

        verify(callbacks, never()).issue(any(),
                org.mockito.ArgumentMatchers.argThat(action -> RankingCommand.SETTLE.equals(action.actionType())));
        verify(incentives, never()).settleRankingDay(any(), any());
        verify(api).editMessageText(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-05-02", "2026-05-03"})
    @DisplayName("执行层独立拒绝尚未结束的统计日")
    void rejectsOpenDayAtConfirmation(String date) {
        var payload = JsonNodeFactory.instance.objectNode().put("statDate", date);
        var action = new BotCallbackAction(RankingCommand.SETTLE, payload, null, null);

        assertThatThrownBy(() -> handler.handleCallback(click(action))).isInstanceOf(ConflictException.class);
        verifyNoInteractions(incentives);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-05-03", "2026-02-29", "2026-5-1", "2026-05-01 extra"})
    @DisplayName("未来日期、无效日历日和多余参数均不触发查询")
    void refusesInvalidDate(String date) {
        assertThatThrownBy(() -> handler.handleCommand(command("rank", date))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(incentives, callbacks);
    }

    private static RankingDaySnapshot settledDay() {
        var row = new RankingEntrySnapshot(MEMBER, null, 1, 35, 100);
        return new RankingDaySnapshot(PAST, true, NOW, 1, new PageResult<>(List.of(row), TOP_TEN, 1));
    }

    private static RankingDaySnapshot unsettledDay() {
        return new RankingDaySnapshot(PAST, false, null, 0, new PageResult<>(List.of(), TOP_TEN, 0));
    }
}
