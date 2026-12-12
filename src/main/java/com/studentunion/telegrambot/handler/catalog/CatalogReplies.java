package com.studentunion.telegrambot.handler.catalog;

import java.util.List;

import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotTextFormatter;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackStore;

/** 车库回复统一使用纯文本。业务参数仅保留在服务端，键盘只携带绑定操作者的一次性令牌。 */
@Component
final class CatalogReplies {
    private final BotCallbackStore callbacks;

    CatalogReplies(BotCallbackStore callbacks) {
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

    /** 旧版本绝不能自动重试。刷新仅重新读取目标，下一次写入须由管理员核对后发起。 */
    TelegramText conflict(TelegramOperator operator, BotCallbackAction refresh) {
        return withButton("操作冲突（409）：目标已被他人修改或状态已变化，请刷新后核对。",
                button(operator, "刷新详情", refresh));
    }
}
