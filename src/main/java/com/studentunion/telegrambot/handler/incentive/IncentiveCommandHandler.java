package com.studentunion.telegrambot.handler.incentive;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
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
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.identity.MemberAdminChat;
import com.studentunion.telegrambot.handler.identity.MemberTarget;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotNavigation;

import static com.studentunion.telegrambot.handler.identity.MemberAdminChat.requireAdmin;

/** 管理员核账、调账和日榜指令。只有确认按钮能够调用记账和日结端口。 */
@Component
final class IncentiveCommandHandler implements BotCommandHandler {
    static final String REASON = "incentive.adjust.reason";
    private static final String CONFIRM = "incentive.adjust.confirm";

    private final IdentityOpsPort identity;
    private final IncentiveOpsPort incentives;
    private final MemberAdminChat chat;
    private final BotCardPresenter presenter;
    private final ConsoleLinkBuilder links;
    private final RankingCommand ranking;
    private final AdjustmentSteps steps;

    IncentiveCommandHandler(IdentityOpsPort identity, IncentiveOpsPort incentives, MemberAdminChat chat,
            BotCardPresenter presenter,
            ConsoleLinkBuilder links, RankingCommand ranking) {
        this.identity = identity;
        this.incentives = incentives;
        this.chat = chat;
        this.presenter = presenter;
        this.links = links;
        this.ranking = ranking;
        this.steps = new AdjustmentSteps(chat, presenter);
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> commands() {
        return Set.of("account", "rank", "adjust");
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> callbackActions() {
        return Set.of(CONFIRM, MemberAdminChat.ADJUST, AdjustmentSteps.KIND, AdjustmentSteps.DIRECTION,
                BotNavigation.LEDGER, BotNavigation.RANKING, RankingCommand.REVIEW, RankingCommand.SETTLE);
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> conversationSteps() {
        return Set.of(AdjustmentSteps.AMOUNT, REASON, RankingCommand.REASON);
    }

    /** 只有核账和调账接受明确的站内会员目标，日榜查询不附加任何账号筛选。 */
    @Override
    public void handleCommand(BotCommandContext context) {
        requireAdmin(context.operator());
        switch (context.command()) {
            case "account" ->
                showAccount(context.operator(), null, MemberTarget.resolve(identity, context.arguments()));
            case "rank" -> ranking.show(context);
            case "adjust" -> startAdjustment(context);
            default -> throw new BusinessException("无效的激励指令。");
        }
    }

    /** 业务键取自服务端保存的调账命令或金额回复编号，理由消息与按钮点击不产生新键。 */
    @Override
    public void handleConversation(BotConversationContext context) {
        TelegramOperator operator = context.operator();
        requireAdmin(operator);
        if (AdjustmentSteps.AMOUNT.equals(context.conversation().stepType())) {
            steps.amount(context);
            return;
        }
        if (RankingCommand.REASON.equals(context.conversation().stepType())) {
            ranking.confirm(context);
            return;
        }
        String reason = MemberAdminChat.reason(context.message().text());
        JsonNode data = context.conversation().payload();
        AdjustmentDraft draft = AdjustmentDraft.from(data);
        String key = adjustmentKey(operator, data.required("commandMessageId").longValue());
        var action = new BotCallbackAction(CONFIRM, draft.payload().put("reason", reason), null, key);
        chat.confirmReason(context, action, "请确认人工调账\n" + draft.summary());
    }

    /** {@inheritDoc} */
    @Override
    public void handleCallback(BotCallbackContext context) {
        requireAdmin(context.operator());
        switch (context.action().actionType()) {
            case MemberAdminChat.ADJUST, AdjustmentSteps.KIND -> steps.choose(context);
            case AdjustmentSteps.DIRECTION -> steps.requestAmount(context);
            case BotNavigation.LEDGER ->
                showAccount(context.operator(), context.message(), MemberTarget.from(context.action().payload()));
            case BotNavigation.RANKING -> ranking.page(context);
            case CONFIRM -> {
                chat.claimConfirmation(context);
                adjust(context);
            }
            case RankingCommand.REVIEW -> ranking.review(context);
            case RankingCommand.SETTLE -> {
                chat.claimConfirmation(context);
                ranking.settle(context);
            }
            default -> throw new BusinessException("无效的激励操作，请重新查询。");
        }
    }

    private void showAccount(TelegramOperator operator, @Nullable TelegramMessage original, MemberTarget member) {
        IncentiveAccountSnapshot account = incentives.accountSnapshot(member.userId());
        StringBuilder text = new StringBuilder("会员账户\n").append(member.label())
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
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        rows.add(List
                .of(presenter.button(operator, "← 返回会员卡", BotNavigation.to(BotNavigation.MEMBER, member.payload()))));
        links.link("admin", "incentives", "accounts", member.userId().toString())
                .ifPresent(url -> rows.add(List.of(new InlineKeyboardButton(BotCardPresenter.CONSOLE, null, url))));
        presenter.show(operator, original, new TelegramText(text.toString(), null, new InlineKeyboardMarkup(rows)));
    }

    private void startAdjustment(BotCommandContext context) {
        AdjustmentDraft draft = AdjustmentDraft.parse(identity, context.arguments());
        ObjectNode data = draft.payload().put("commandMessageId", context.message().messageId());
        chat.requestReason(context.operator(), null, new BotConversation(REASON, data), "人工调账\n" + draft.summary());
    }

    /** 只从已认领的动作还原业务键。即使同一动作重试，激励账本也会按原键返回同一笔分录。 */
    private void adjust(BotCallbackContext context) {
        AdjustmentDraft draft = AdjustmentDraft.from(context.action().payload());
        AccountAdjustmentCommand command = draft.command(context.action());
        ManualAdjustmentSnapshot result = incentives.adjustAccount(draft.member().userId(), command,
                context.operator().actor());
        String receipt = "调账已入账\n" + draft.summary() + "\n余额 " + result.balanceBefore() + " → "
                + result.balanceAfter() + "\n分录 " + result.ledgerEntryId();
        UUID id = draft.member().userId();
        chat.finishMember(context, draft.member(), receipt,
                () -> MemberAdminChat.banner(identity.userDetail(id), incentives.accountSnapshot(id)));
    }

    /**
     * 消息编号仅在当前私聊内唯一。命令模式使用 /adjust 消息号，引导模式使用金额回复消息号。
     * 与绑定双方标识共同派生业务键，重投同一步骤沿用原键，从同一会员卡再次调账则另取新键。
     */
    private static String adjustmentKey(TelegramOperator operator, long commandMessageId) {
        String source = operator.userId() + ":" + operator.telegramUserId() + ":" + commandMessageId;
        return "tg-adjust:" + UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8));
    }
}
