package com.studentunion.telegrambot.handler.incentive;

import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.identity.MemberAdminChat;
import com.studentunion.telegrambot.handler.identity.MemberTarget;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotNavigation;

/** 选择账本、方向及输入金额只构造草稿。理由与最终入账复用命令路径。 */
final class AdjustmentSteps {
    static final String KIND = "incentive.adjust.kind";
    static final String DIRECTION = "incentive.adjust.direction";
    static final String AMOUNT = "incentive.adjust.amount";

    private final MemberAdminChat chat;
    private final BotCardPresenter presenter;

    AdjustmentSteps(MemberAdminChat chat, BotCardPresenter presenter) {
        this.chat = chat;
        this.presenter = presenter;
    }

    void choose(BotCallbackContext context) {
        TelegramOperator operator = context.operator();
        JsonNode data = context.action().payload();
        MemberTarget target = MemberTarget.from(data);
        boolean ledger = MemberAdminChat.ADJUST.equals(context.action().actionType());
        String title = ledger ? "请选择账本" : kindLabel(data) + " · 请选择方向";
        List<InlineKeyboardButton> choices = ledger
                ? List.of(presenter.button(operator, "积分", ledger(target, "POINTS")),
                        presenter.button(operator, "信誉", ledger(target, "REPUTATION")))
                : List.of(presenter.button(operator, "增加", direction(data, "CREDIT")),
                        presenter.button(operator, "扣减", direction(data, "DEBIT")));
        InlineKeyboardButton back = presenter.button(operator, "← 返回会员卡",
                BotNavigation.to(BotNavigation.MEMBER, target.payload()));
        var keyboard = new InlineKeyboardMarkup(List.of(choices, List.of(back)));
        presenter.show(operator, context.message(), new TelegramText("人工调账\n" + target.label() + "\n" + title,
                null, keyboard));
    }

    void requestAmount(BotCallbackContext context) {
        JsonNode data = context.action().payload();
        String change = "CREDIT".equals(data.required("direction").asString()) ? "增加" : "扣减";
        chat.begin(context.operator(), context.message(), new BotConversation(AMOUNT, data),
                "人工调账\n" + MemberTarget.from(data).label() + "\n" + kindLabel(data) + " · " + change
                        + "\n请回复正整数金额，下一步填写理由。");
    }

    /** 用金额消息编号标识本次意图，同一张 SPA 卡片发起的不同调账不能共用键。 */
    void amount(BotConversationContext context) {
        String text = context.message().text();
        if (text == null || !text.strip().matches("[0-9]+")) {
            throw new BusinessException("调账金额必须为正整数。");
        }
        JsonNode data = context.conversation().payload();
        var draft = new AdjustmentDraft(MemberTarget.from(data), data.required("kind").asString(),
                data.required("direction").asString(), AdjustmentDraft.parseAmount(text.strip()));
        ObjectNode payload = draft.payload().put("commandMessageId", context.message().messageId());
        chat.nextReason(context, new BotConversation(IncentiveCommandHandler.REASON, payload),
                "人工调账\n" + draft.summary());
    }

    private static String kindLabel(JsonNode data) {
        return "POINTS".equals(data.required("kind").asString()) ? "积分" : "信誉";
    }

    private static BotCallbackAction ledger(MemberTarget target, String kind) {
        return new BotCallbackAction(KIND, target.payload().put("kind", kind), null, null);
    }

    private static BotCallbackAction direction(JsonNode data, String direction) {
        ObjectNode payload = MemberTarget.from(data).payload()
                .put("kind", data.required("kind").asString()).put("direction", direction);
        return new BotCallbackAction(DIRECTION, payload, null, null);
    }
}
