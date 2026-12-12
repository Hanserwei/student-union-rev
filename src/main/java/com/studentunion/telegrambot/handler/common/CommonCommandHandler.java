package com.studentunion.telegrambot.handler.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotTextFormatter;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.catalog.CatalogMenu;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackStore;

/** 操作员私聊入口。菜单按钮只记录意图，点击后以本次查询到的角色和城市授权生成回复。 */
@Component
final class CommonCommandHandler implements BotCommandHandler {
    private static final String WHOAMI = "common.whoami";
    private static final String STATS = "common.stats";
    private static final int MESSAGE_LIMIT = 4096;

    private final TelegramApiClient api;
    private final BotCallbackStore callbacks;
    private final ConsoleLinkBuilder links;
    private final CityStatsQueryService cities;
    private final SiteStatsQueryService site;

    CommonCommandHandler(TelegramApiClient api, BotCallbackStore callbacks, ConsoleLinkBuilder links,
            CityStatsQueryService cities, SiteStatsQueryService site) {
        this.api = api;
        this.callbacks = callbacks;
        this.links = links;
        this.cities = cities;
        this.site = site;
    }

    /** 取消命令保留给分发器，确保对话期间也能退出。 */
    @Override
    public Set<String> commands() {
        return Set.of("start", "help", "whoami", "stats");
    }

    /** 专区快捷入口直接路由给车库处理器。 */
    @Override
    public Set<String> callbackActions() {
        return Set.of(WHOAMI, STATS);
    }

    /** 按当前站内角色分流私聊指令，城市参数只影响统计范围。 */
    @Override
    public void handleCommand(BotCommandContext context) {
        TelegramOperator operator = context.operator();
        switch (context.command()) {
            case "start", "help" -> menu(operator);
            case "whoami" -> identity(operator);
            case "stats" -> stats(operator, context.arguments());
        }
    }

    /** 旧菜单也按点击时的角色分流，不沿用签发时的管理员权限。 */
    @Override
    public void handleCallback(BotCallbackContext context) {
        switch (context.action().actionType()) {
            case WHOAMI -> identity(context.operator());
            case STATS -> stats(context.operator(), "");
        }
    }

    private void menu(TelegramOperator operator) {
        boolean admin = operator.actor().hasRole(ActorRole.ADMIN);
        String text = String.join("\n",
                admin ? "管理员菜单" : "审核员菜单",
                "/start 打开菜单",
                "/help 查看可用指令",
                "/whoami 查看站内身份与审核城市",
                "/stats [cityCode] " + (admin ? "查看运营统计" : "查看授权城市的待审档案与报告数"),
                "/cancel 退出当前对话");
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        rows.add(List.of(shortcut(operator, "我的身份", WHOAMI),
                shortcut(operator, admin ? "运营统计" : "待审统计", STATS)));
        if (admin) {
            text += "\n\n" + CatalogMenu.help();
            String token = callbacks.issue(operator, CatalogMenu.collections());
            rows.add(List.of(new InlineKeyboardButton("浏览专区", token, null)));
        }
        api.sendMessage(operator.telegramUserId(), new TelegramText(text, null, new InlineKeyboardMarkup(rows)));
    }

    private InlineKeyboardButton shortcut(TelegramOperator operator, String label, String action) {
        String token = callbacks.issue(operator,
                new BotCallbackAction(action, JsonNodeFactory.instance.objectNode(), null, null));
        return new InlineKeyboardButton(label, token, null);
    }

    private void identity(TelegramOperator operator) {
        String roles = operator.actor().roles().stream().sorted().map(ActorRole::roleName)
                .collect(Collectors.joining("、"));
        sendLines(operator, String.join("\n",
                "站内用户名：" + operator.username(),
                "昵称：" + operator.displayName(),
                "角色：" + roles,
                "授权审核城市", cities.reviewCities(operator.actor())));
    }

    private void stats(TelegramOperator operator, String arguments) {
        if (!arguments.isEmpty() && !arguments.matches(CityCode.REGEX)) {
            api.sendMessage(operator.telegramUserId(), "用法：/stats [cityCode]，城市代码为 1–16 位小写字母或数字。");
            return;
        }
        CityCode city = arguments.isEmpty() ? null : new CityCode(arguments);
        if (!operator.actor().hasRole(ActorRole.ADMIN)) {
            sendLines(operator, cities.reviewSummary(operator.actor(), city));
            return;
        }

        String summary = cities.adminSummary(city) + "\n\n" + site.summary();
        InlineKeyboardMarkup keyboard = links.link("admin", "dashboard")
                .map(url -> new InlineKeyboardMarkup(List.of(List.of(new InlineKeyboardButton("打开管理台", null, url)))))
                .orElse(null);
        api.sendMessage(operator.telegramUserId(), new TelegramText(summary, null, keyboard));
    }

    /** 分城数量没有固定上限，按行拆分纯文本，保持城市与对应计数在同一条消息中。 */
    private void sendLines(TelegramOperator operator, String text) {
        var message = new StringBuilder();
        for (String line : text.lines().toList()) {
            if (!message.isEmpty() && message.length() + 1 + line.length() > MESSAGE_LIMIT) {
                api.sendMessage(operator.telegramUserId(), message.toString());
                message.setLength(0);
            }
            if (!message.isEmpty()) {
                message.append('\n');
            }
            message.append(BotTextFormatter.truncate(line, MESSAGE_LIMIT));
        }
        api.sendMessage(operator.telegramUserId(), message.toString());
    }
}
