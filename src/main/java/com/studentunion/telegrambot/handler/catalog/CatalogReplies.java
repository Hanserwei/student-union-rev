package com.studentunion.telegrambot.handler.catalog;

import java.util.List;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotTextFormatter;
import com.studentunion.telegrambot.state.BotNavigation;

/** 档案和专区共用的键盘与回执。业务参数留在服务端，写按钮绑定操作者且只能认领一次。 */
final class CatalogReplies {
    private CatalogReplies() {}

    static TelegramText text(String message) {
        return withButtons(message, List.of());
    }

    static TelegramText withButton(String message, InlineKeyboardButton button) {
        return withButtons(message, List.of(List.of(button)));
    }

    static TelegramText withButtons(String message, List<List<InlineKeyboardButton>> rows) {
        return new TelegramText(BotTextFormatter.truncate(message, 4096), null,
                rows.isEmpty() ? null : new InlineKeyboardMarkup(rows));
    }

    static List<InlineKeyboardButton> tabs(BotCardPresenter presenter, TelegramOperator operator, boolean collections) {
        return List.of(
                presenter.button(operator, BotCardPresenter.tab("档案管理", !collections),
                        BotNavigation.to(BotNavigation.LISTINGS)),
                presenter.button(operator, BotCardPresenter.tab("专区管理", collections), CatalogMenu.collections()));
    }
}
