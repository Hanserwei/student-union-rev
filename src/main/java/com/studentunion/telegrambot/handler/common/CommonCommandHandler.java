package com.studentunion.telegrambot.handler.common;

import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.region.CitySummary;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.telegrambot.banner.BannerMetric;
import com.studentunion.telegrambot.banner.BannerSpec;
import com.studentunion.telegrambot.banner.BannerTone;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.state.BotNavigation;

import static com.studentunion.telegrambot.handler.BotCardPresenter.CONSOLE;
import static com.studentunion.telegrambot.handler.BotCardPresenter.REFRESH;
import static com.studentunion.telegrambot.handler.BotCardPresenter.REVIEW_CONSOLE;
import static com.studentunion.telegrambot.handler.BotTextFormatter.code;
import static com.studentunion.telegrambot.handler.BotTextFormatter.escapeHtml;
import static com.studentunion.telegrambot.state.BotNavigation.to;

/** 首页只签发只读路由。点击后由目标处理器独立复核实时角色和城市。 */
@Component
final class CommonCommandHandler implements BotCommandHandler {
    private static final int CITY_PAGE = 5;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss 'UTC'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);
    private final BotCardPresenter cards;
    private final ConsoleLinkBuilder links;
    private final CityStatsQueryService cities;
    private final SiteStatsQueryService site;
    private final Clock clock;

    CommonCommandHandler(BotCardPresenter cards, ConsoleLinkBuilder links, CityStatsQueryService cities,
            SiteStatsQueryService site, Clock clock) {
        this.cards = cards;
        this.links = links;
        this.cities = cities;
        this.site = site;
        this.clock = clock;
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> commands() {
        return Set.of("start", "help", "whoami", "stats");
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> callbackActions() {
        return Set.of(BotNavigation.HOME, BotNavigation.IDENTITY, BotNavigation.STATS);
    }

    /** {@inheritDoc} */
    @Override
    public void handleCommand(BotCommandContext context) {
        TelegramOperator operator = context.operator();
        switch (context.command()) {
            case "start" -> home(operator, null);
            case "help" -> help(operator);
            case "whoami" -> identity(operator, null, 0);
            case "stats" -> stats(operator, null, context.arguments());
        }
    }

    /** {@inheritDoc} */
    @Override
    public void handleCallback(BotCallbackContext context) {
        JsonNode data = context.action().payload();
        switch (context.action().actionType()) {
            case BotNavigation.HOME -> home(context.operator(), context.message());
            case BotNavigation.IDENTITY ->
                identity(context.operator(), context.message(), data.path("page").intValue(0));
            case BotNavigation.STATS -> stats(context.operator(), context.message(), data.path("city").stringValue(""));
        }
    }

    /** 首页不向纯审核员查询管理员指标；未配置管理台时，用身份入口补齐工具栏。 */
    private void home(TelegramOperator operator, @Nullable TelegramMessage original) {
        boolean admin = operator.actor().hasRole(ActorRole.ADMIN);
        WorkspaceSummary summary = admin
                ? site.home(cities.overview(null))
                : cities.reviewSummary(operator.actor(), null, true);
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        InlineKeyboardButton refresh = nav(operator, REFRESH, BotNavigation.HOME);
        if (admin) {
            rows.add(List.of(nav(operator, "📋 审核中心 (" + summary.pendingReports() + ")", BotNavigation.REVIEW),
                    nav(operator, "🏠 档案与专区", BotNavigation.LISTINGS)));
            rows.add(List.of(nav(operator, "📢 内容运营", BotNavigation.CONTENT),
                    nav(operator, "👤 会员与积分", BotNavigation.MEMBERS)));
            rows.add(List.of(nav(operator, "🔨 竞拍与日榜", BotNavigation.AUCTIONS),
                    nav(operator, "⚙️ 系统运维", BotNavigation.EVENTS)));
            rows.add(List.of(refresh,
                    links.link("admin", "dashboard").map(url -> new InlineKeyboardButton(CONSOLE, null, url))
                            .orElseGet(() -> nav(operator, "👤 我的身份", BotNavigation.IDENTITY))));
        } else {
            rows.add(List.of(nav(operator, "📋 审核中心", BotNavigation.REVIEW),
                    nav(operator, "👤 我的身份", BotNavigation.IDENTITY)));
            rows.add(List.of(refresh, links.link("review", "reports")
                    .map(url -> new InlineKeyboardButton(REVIEW_CONSOLE, null, url))
                    .orElseGet(() -> nav(operator, "审核统计", BotNavigation.STATS))));
        }
        String text = "<b>运营工作台</b>\n" + (admin ? "管理员 " : "审核员 ") + code(operator.username())
                + "\n" + escapeHtml(summary.text())
                + "\n<i>更新于 " + TIME.format(clock.instant()) + "</i>";
        cards.home(operator, original, new TelegramText(text, "HTML", new InlineKeyboardMarkup(rows)),
                summary.banner());
    }

    private void help(TelegramOperator operator) {
        var text = new StringBuilder("""
                <b>工作台命令速查</b>
                /start 打开首页
                /help 命令速查
                /whoami 我的身份与授权城市
                /stats [cityCode] 查看统计
                /cancel 取消当前输入
                """);
        for (MenuEntry entry : MenuEntry.values()) {
            if (entry.visibleTo(operator.actor())) {
                text.append('\n').append(entry.help());
            }
        }
        cards.show(operator, null, new TelegramText(text.toString(), "HTML", null));
    }

    /** 目录很长时原地翻页，避免截断末尾城市或连续发送多条消息。 */
    private void identity(TelegramOperator operator, @Nullable TelegramMessage original, int page) {
        List<CitySummary> directory = cities.reviewCities(operator.actor(), null);
        int current = Math.min(page, Math.max(0, directory.size() - 1) / CITY_PAGE);
        int start = current * CITY_PAGE;
        int end = Math.min(start + CITY_PAGE, directory.size());
        String roles = operator.actor().roles().stream().sorted().map(ActorRole::roleName)
                .collect(Collectors.joining("、"));
        String names = directory.isEmpty()
                ? "暂无授权审核城市"
                : directory.subList(start, end).stream()
                        .map(CityStatsQueryService::label).collect(Collectors.joining("\n"));
        String text = "<b>我的身份</b>\n站内用户名 " + code(operator.username()) + "\n昵称 "
                + escapeHtml(OperatorText.summary(operator.displayName(), 50)) + "\n角色 " + escapeHtml(roles)
                + "\n授权审核城市 · " + directory.size() + "\n" + escapeHtml(names);
        var row = new ArrayList<InlineKeyboardButton>();
        if (current > 0) {
            row.add(directoryButton(operator, "上一页", current - 1));
        }
        row.add(directoryButton(operator, REFRESH, current));
        if (end < directory.size()) {
            row.add(directoryButton(operator, "下一页", current + 1));
        }
        cards.show(operator, original, new TelegramText(text, "HTML", new InlineKeyboardMarkup(List.of(row))));
    }

    private void stats(TelegramOperator operator, @Nullable TelegramMessage original, String argument) {
        if (!argument.isEmpty() && !argument.matches(CityCode.REGEX)) {
            cards.show(operator, original, new TelegramText("用法 /stats [cityCode]，请提供有效的城市代码。", null, null));
            return;
        }
        CityCode city = argument.isEmpty() ? null : new CityCode(argument);
        boolean admin = operator.actor().hasRole(ActorRole.ADMIN);
        WorkspaceSummary summary = admin ? adminStats(city) : cities.reviewSummary(operator.actor(), city, false);
        var row = new ArrayList<InlineKeyboardButton>();
        row.add(cards.button(operator, REFRESH, to(BotNavigation.STATS, JsonNodeFactory.instance.objectNode()
                .put("city", argument))));
        if (admin) {
            links.link("admin", "dashboard").ifPresent(url -> row.add(new InlineKeyboardButton(CONSOLE, null, url)));
        }
        TelegramText card = new TelegramText(summary.text(), null, new InlineKeyboardMarkup(List.of(row)));
        cards.show(operator, original, card, summary::banner);
    }

    private WorkspaceSummary adminStats(@Nullable CityCode city) {
        CityOverview overview = cities.overview(city);
        var banner = new BannerSpec("运营统计", city == null ? "全站" : city.value(), "管理员 · 审核与媒体任务",
                BannerTone.INFO, List.of(BannerMetric.pending("待审报告", overview.review().pendingCount()),
                        BannerMetric.pending("待核验档案", overview.listings().pendingComplianceListings()),
                        new BannerMetric("今日通过", overview.review().approvedTodayCount(), BannerTone.GOOD),
                        BannerMetric.failures("媒体失败任务", overview.jobs().failedJobCount())));
        return new WorkspaceSummary(banner, cities.adminSummary(city, overview) + "\n" + site.summary(),
                overview.review().pendingCount());
    }

    private InlineKeyboardButton directoryButton(TelegramOperator operator, String label, int page) {
        return cards.button(operator, label, to(BotNavigation.IDENTITY, JsonNodeFactory.instance.objectNode()
                .put("page", page)));
    }

    private InlineKeyboardButton nav(TelegramOperator operator, String label, String route) {
        return cards.button(operator, label, to(route));
    }
}
