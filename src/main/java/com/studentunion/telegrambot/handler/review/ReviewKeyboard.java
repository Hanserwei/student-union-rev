package com.studentunion.telegrambot.handler.review;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackStore;

/** 每条消息单独构建键盘，按钮只带绑定当前操作员的一次性短令牌。 */
final class ReviewKeyboard {
    private final BotCallbackStore callbacks;
    private final TelegramOperator operator;
    private final List<List<InlineKeyboardButton>> rows = new ArrayList<>();

    ReviewKeyboard(BotCallbackStore callbacks, TelegramOperator operator) {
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

    void link(String label, String url) {
        rows.add(List.of(new InlineKeyboardButton(label, null, url)));
    }

    TelegramText message(String text) {
        return new TelegramText(text, null, rows.isEmpty() ? null : new InlineKeyboardMarkup(rows));
    }
}
