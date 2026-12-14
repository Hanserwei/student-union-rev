package com.studentunion.telegrambot.handler.incentive;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.api.RankingDaySnapshot;
import com.studentunion.incentive.api.RankingEntrySnapshot;
import com.studentunion.incentive.api.RankingSettlementSnapshot;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.auction.AuctionDashboard;
import com.studentunion.telegrambot.handler.identity.MemberAdminChat;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotNavigation;

import static com.studentunion.telegrambot.handler.BotTextFormatter.code;

/** 发言日榜交互。统计日始终取 UTC，补结关闭整个统计日，展示的前十名不限定发奖范围。 */
@Component
final class RankingCommand {
    static final String REVIEW = "incentive.rank.review";
    static final String REASON = "incentive.rank.reason";
    static final String SETTLE = "incentive.rank.settle";
    private static final PageQuery TOP_TEN = PageQuery.of(0, 10);

    private final IncentiveOpsPort incentives;
    private final MemberAdminChat chat;
    private final BotCardPresenter presenter;
    private final Clock clock;
    private final AuctionDashboard dashboard;

    RankingCommand(IncentiveOpsPort incentives, MemberAdminChat chat, BotCardPresenter presenter, Clock clock,
            AuctionDashboard dashboard) {
        this.incentives = incentives;
        this.chat = chat;
        this.presenter = presenter;
        this.clock = clock;
        this.dashboard = dashboard;
    }

    /** 未结算的历史日仍按实时成绩展示，空榜也可以在人工确认后关闭。 */
    void show(BotCommandContext context) {
        show(context.operator(), null, context.arguments());
    }

    void page(BotCallbackContext context) {
        show(context.operator(), context.message(), context.action().payload().path("statDate").stringValue(""));
    }

    /** 在展示补结影响前重新查询，避免为定时任务已结算的旧榜单再次签发确认按钮。 */
    void review(BotCallbackContext context) {
        LocalDate date = endedDay(context.action());
        RankingDaySnapshot day = incentives.rankingDay(date, null, TOP_TEN);
        if (day.settled()) {
            presenter.show(context.operator(), context.message(), date + " UTC 日榜已结算，无需补结。");
            return;
        }
        ObjectNode data = JsonNodeFactory.instance.objectNode()
                .put("statDate", date.toString()).put("participantCount", day.participantCount());
        chat.requestReason(context.operator(), context.message(), new BotConversation(REASON, data),
                "补结 " + date + " UTC 日榜");
    }

    /** 结算会发奖并关闭当日采样，必须确认目标统计日、全榜影响和审计理由。 */
    void confirm(BotConversationContext context) {
        String reason = MemberAdminChat.reason(context.message().text());
        LocalDate date = parseDate(context.conversation().payload().required("statDate").asString());
        long count = context.conversation().payload().required("participantCount").longValue();
        String summary = "确认补结 " + date + " UTC 日榜？\n当前全榜 " + count
                + " 人。将按结算时的成绩发放奖励，结算后不再接受该日采样。";
        ObjectNode data = JsonNodeFactory.instance.objectNode().put("statDate", date.toString()).put("reason", reason);
        chat.confirmReason(context, new BotCallbackAction(SETTLE, data, null, null), summary);
    }

    /** 由激励端口在日期锁内最终判断是否已经结算，调度器抢先结算时沿用首次回执。 */
    void settle(BotCallbackContext context) {
        LocalDate date = endedDay(context.action());
        String reason = MemberAdminChat.reason(context.action().payload().path("reason").stringValue(null));
        RankingSettlementSnapshot result = incentives.settleRankingDay(date, reason);
        String status = result.alreadySettled() ? "已结算，未重复发奖" : "补结完成";
        String receipt = result.statDate() + " UTC 日榜" + status + "\n结算人数 " + result.settledCount()
                + " · 结算时间 " + result.settledAt();
        presenter.show(context.operator(), context.message(), new TelegramText(receipt, null, null),
                context.message().hasPhoto() ? dashboard::banner : null);
    }

    /** 日期快捷键与补结门槛使用同一个 UTC 时间快照。 */
    private void show(TelegramOperator operator, @Nullable TelegramMessage original, String argument) {
        LocalDate today = today();
        LocalDate date = argument.isBlank() ? today : parseDate(argument);
        if (date.isAfter(today)) {
            throw new BusinessException("只能查看 UTC 今日或历史日榜。");
        }
        RankingDaySnapshot day = incentives.rankingDay(date, null, TOP_TEN);
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        rows.add(dashboard.tabs(operator, true));
        LocalDate yesterday = today.minusDays(1);
        rows.add(List.of(presenter.button(operator, BotCardPresenter.tab("昨日", date.equals(yesterday)),
                action(BotNavigation.RANKING, yesterday)),
                presenter.button(operator, BotCardPresenter.tab("今日", date.equals(today)),
                        action(BotNavigation.RANKING, today))));
        if (date.isBefore(today) && !day.settled()) {
            rows.add(List.of(presenter.button(operator, "✅ 补结日榜", action(REVIEW, date))));
        }
        rows.add(List.of(presenter.button(operator, BotCardPresenter.REFRESH, action(BotNavigation.RANKING, date))));
        presenter.show(operator, original, new TelegramText(format(day, today), "HTML", new InlineKeyboardMarkup(rows)),
                dashboard::banner);
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private LocalDate endedDay(BotCallbackAction action) {
        LocalDate date = parseDate(action.payload().path("statDate").stringValue(""));
        if (!date.isBefore(today())) {
            throw new ConflictException("只能补结已结束的 UTC 统计日");
        }
        return date;
    }

    private static LocalDate parseDate(String input) {
        try {
            if (input.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                return LocalDate.parse(input);
            }
        } catch (DateTimeParseException invalid) {
            // 日期形状正确但日历中不存在，统一返回命令提示。
        }
        throw new BusinessException("请使用有效的 UTC 日期，格式为 /rank YYYY-MM-DD。");
    }

    private static BotCallbackAction action(String type, LocalDate date) {
        ObjectNode data = JsonNodeFactory.instance.objectNode().put("statDate", date.toString());
        return new BotCallbackAction(type, data, null, null);
    }

    private static String format(RankingDaySnapshot day, LocalDate today) {
        String title = day.settled() ? "日终榜（已结算）" : day.statDate().equals(today) ? "今日实时榜" : "日终榜（待结算）";
        StringBuilder text = new StringBuilder("<b>" + title + "</b> · " + code(day.statDate().toString()) + " UTC")
                .append("\n参榜 ").append(day.participantCount()).append(" 人 · 前 10 名");
        if (day.rankings().isEmpty()) {
            text.append("\n暂无发言记录。");
        }
        int index = 0;
        boolean compact = day.rankings().items().size() > 8;
        for (RankingEntrySnapshot row : day.rankings().items()) {
            text.append(compact && index % 2 != 0 ? "   |   " : "\n").append(row.rankPosition()).append(". ")
                    .append(code(Objects.requireNonNullElse(row.username(), row.userId().toString())))
                    .append(" · ").append(row.messageCount()).append(" 条");
            index++;
            if (day.settled()) {
                text.append(" · 奖励 ").append(row.rewardPoints()).append(" 积分");
            }
        }
        return text.toString();
    }
}
