package com.studentunion.telegrambot.handler.review;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.telegrambot.banner.ReviewMetrics;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;

/** 每条消息单独构建键盘，按钮只带绑定当前操作员的短令牌。 */
final class ReviewKeyboard {
    private final BotCallbackRepository callbacks;
    private final TelegramOperator operator;
    private final List<List<InlineKeyboardButton>> rows = new ArrayList<>();

    ReviewKeyboard(BotCallbackRepository callbacks, TelegramOperator operator) {
        this.callbacks = callbacks;
        this.operator = operator;
    }

    static ObjectNode city(CityCode city) {
        return JsonNodeFactory.instance.objectNode().put("city", city.value());
    }

    static ObjectNode target(CityCode city, UUID id) {
        return city(city).put("id", id.toString());
    }

    void add(String label, ReviewAction action, ObjectNode data, @Nullable Long version) {
        var callback = new BotCallbackAction(action.route(), data, version, null);
        rows.add(List.of(new InlineKeyboardButton(label, callbacks.issue(operator, callback), null)));
    }

    void tabs(CityCode city, ReviewMetrics metrics, ReviewAction selected) {
        rows.add(List.of(
                tab("待审报告 (" + metrics.reports() + ")", ReviewAction.REPORTS, city, selected == ReviewAction.REPORTS),
                tab("待核验档案 (" + metrics.listings() + ")", ReviewAction.LISTINGS, city,
                        selected == ReviewAction.LISTINGS)));
    }

    void back(CityCode city) {
        add("← 返回审核中心", ReviewAction.HOME, city(city), null);
    }

    void link(String label, String url) {
        rows.add(List.of(new InlineKeyboardButton(label, null, url)));
    }

    TelegramText html(String text) {
        return new TelegramText(text, "HTML", new InlineKeyboardMarkup(rows));
    }

    TelegramText message(String text) {
        return new TelegramText(text, null, rows.isEmpty() ? null : new InlineKeyboardMarkup(rows));
    }

    private InlineKeyboardButton tab(String label, ReviewAction action, CityCode city, boolean selected) {
        var button = new BotCallbackAction(action.route(), city(city).put("page", 0), null, null);
        return new InlineKeyboardButton(BotCardPresenter.tab(label, selected), callbacks.issue(operator, button), null);
    }
}
