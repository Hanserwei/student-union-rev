package com.studentunion.telegrambot.handler.catalog;

import java.util.List;

import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotTextFormatter;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotNavigation;

/** 档案和专区共用的键盘与回执。业务参数留在服务端，写按钮绑定操作者且只能认领一次。 */
@Component
final class CatalogReplies {
    private final BotCallbackRepository callbacks;

    CatalogReplies(BotCallbackRepository callbacks) {
        this.callbacks = callbacks;
    }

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

    InlineKeyboardButton button(TelegramOperator operator, String label, BotCallbackAction action) {
        return new InlineKeyboardButton(label, callbacks.issue(operator, action), null);
    }

    List<InlineKeyboardButton> tabs(TelegramOperator operator, boolean collections) {
        return List.of(
                button(operator, BotCardPresenter.tab("档案管理", !collections), BotNavigation.to(BotNavigation.LISTINGS)),
                button(operator, BotCardPresenter.tab("专区管理", collections), CatalogMenu.collections()));
    }

    /** 旧版本绝不能自动重试。刷新仅重新读取目标，下一次写入须由管理员核对后发起。 */
    TelegramText conflict(TelegramOperator operator, BotCallbackAction refresh) {
        return withButton("操作冲突（409）：目标已被他人修改或状态已变化，请刷新后核对。",
                button(operator, BotCardPresenter.REFRESH, refresh));
    }
}
