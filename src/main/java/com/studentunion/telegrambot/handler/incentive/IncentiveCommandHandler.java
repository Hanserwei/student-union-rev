package com.studentunion.telegrambot.handler.incentive;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.incentive.api.AccountAdjustmentCommand;
import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.api.ManualAdjustmentSnapshot;
import com.studentunion.incentive.api.PointsLedgerSummary;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.identity.MemberAdminChat;
import com.studentunion.telegrambot.handler.identity.MemberTarget;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;

import static com.studentunion.telegrambot.handler.identity.MemberAdminChat.requireAdmin;

/** 管理员核账、调账和日榜指令。只有确认按钮能够调用记账和日结端口。 */
@Component
final class IncentiveCommandHandler implements BotCommandHandler {
    private static final String REASON = "incentive.adjust.reason";
    private static final String CONFIRM = "incentive.adjust.confirm";

    private final IdentityOpsPort identity;
    private final IncentiveOpsPort incentives;
    private final MemberAdminChat chat;
    private final ConsoleLinkBuilder links;
    private final RankingCommand ranking;

    IncentiveCommandHandler(IdentityOpsPort identity, IncentiveOpsPort incentives, MemberAdminChat chat,
            ConsoleLinkBuilder links, RankingCommand ranking) {
        this.identity = identity;
        this.incentives = incentives;
        this.chat = chat;
        this.links = links;
        this.ranking = ranking;
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> commands() {
        return Set.of("account", "rank", "adjust");
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> callbackActions() {
        return Set.of(CONFIRM, RankingCommand.REVIEW, RankingCommand.SETTLE);
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> conversationSteps() {
        return Set.of(REASON, RankingCommand.REASON);
    }

    /** 只有核账和调账接受明确的站内会员目标，日榜查询不附加任何账号筛选。 */
    @Override
    public void handleCommand(BotCommandContext context) {
        requireAdmin(context.operator());
        switch (context.command()) {
            case "account" -> showAccount(context);
            case "rank" -> ranking.show(context);
            case "adjust" -> startAdjustment(context);
            default -> throw new BusinessException("无效的激励指令。");
        }
    }

    /** 确认卡片使用服务端保存的原始命令标识派生业务键，不接受管理员填写的键或点击事件编号。 */
    @Override
    public void handleConversation(BotConversationContext context) {
        TelegramOperator operator = context.operator();
        requireAdmin(operator);
        if (RankingCommand.REASON.equals(context.conversation().stepType())) {
            ranking.confirm(context);
            return;
        }
        String reason = MemberAdminChat.reason(context.message().text());
        JsonNode data = context.conversation().payload();
        AdjustmentDraft draft = AdjustmentDraft.from(data);
        String key = adjustmentKey(operator, data.required("commandMessageId").longValue());
        var action = new BotCallbackAction(CONFIRM, draft.payload().put("reason", reason), null, key);
        chat.confirmReason(operator, action, "请确认人工调账\n" + draft.summary() + "\n理由 " + reason);
    }

    /** {@inheritDoc} */
    @Override
    public void handleCallback(BotCallbackContext context) {
        requireAdmin(context.operator());
        switch (context.action().actionType()) {
            case CONFIRM -> adjust(context);
            case RankingCommand.REVIEW -> ranking.review(context);
            case RankingCommand.SETTLE -> ranking.settle(context);
            default -> throw new BusinessException("无效的激励操作，请重新查询。");
        }
    }

    private void showAccount(BotCommandContext context) {
        MemberTarget member = MemberTarget.resolve(identity, context.arguments());
        IncentiveAccountSnapshot account = incentives.accountSnapshot(member.userId());
        StringBuilder text = new StringBuilder("会员账户 ").append(member.label())
                .append("\n可用积分 ").append(account.availablePoints())
                .append(" · 冻结积分 ").append(account.frozenPoints())
                .append(" · 信誉余额 ").append(account.reputationScore())
                .append("\n最近 5 条积分流水（UTC）");
        if (account.recentPointsEntries().isEmpty()) {
            text.append("\n暂无流水。");
        }
        for (PointsLedgerSummary entry : account.recentPointsEntries()) {
            text.append("\n%s %s · 可用 %+d · 冻结 %+d".formatted(
                    entry.occurredAt(), entry.entryType(), entry.availableDelta(), entry.frozenDelta()));
        }
        List<List<InlineKeyboardButton>> rows = links
                .link("admin", "incentives", "accounts", member.userId().toString())
                .map(url -> List.of(List.of(new InlineKeyboardButton("在管理台核账", null, url))))
                .orElseGet(List::of);
        chat.send(context.operator(), text.toString(), rows);
    }

    private void startAdjustment(BotCommandContext context) {
        AdjustmentDraft draft = AdjustmentDraft.parse(identity, context.arguments());
        ObjectNode data = draft.payload().put("commandMessageId", context.message().messageId());
        chat.requestReason(context.operator(), new BotConversation(REASON, data), "人工调账\n" + draft.summary());
    }

    /** 只从已认领的动作还原业务键。即使同一动作重试，激励账本也会按原键返回同一笔分录。 */
    private void adjust(BotCallbackContext context) {
        AdjustmentDraft draft = AdjustmentDraft.from(context.action().payload());
        AccountAdjustmentCommand command = draft.command(context.action());
        ManualAdjustmentSnapshot result = incentives.adjustAccount(draft.member().userId(), command,
                context.operator().actor());
        chat.finish(context, "调账已入账\n" + draft.summary() + "\n余额 " + result.balanceBefore() + " → "
                + result.balanceAfter() + "\n分录 " + result.ledgerEntryId());
    }

    /**
     * 消息编号仅在当前私聊内唯一。绑定双方和原命令编号共同确定一笔调账，
     * 同一理由步骤并发处理时也只能签发一个确认按钮，新命令则有独立的业务键。
     */
    private static String adjustmentKey(TelegramOperator operator, long commandMessageId) {
        String source = operator.userId() + ":" + operator.telegramUserId() + ":" + commandMessageId;
        return "tg-adjust:" + UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8));
    }
}
