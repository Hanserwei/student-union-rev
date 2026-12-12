package com.studentunion.telegrambot.handler.auction;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.auction.api.AuctionCancellationSnapshot;
import com.studentunion.auction.api.AuctionChangeSnapshot;
import com.studentunion.auction.api.AuctionDetailSnapshot;
import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationStore;

/** 竞拍应急入口。每轮都使用分发器刚核验的管理员身份，只有二次确认按钮可以提交场次变更。 */
@Component
final class AuctionCommandHandler implements BotCommandHandler {
    private static final String CANCEL_REASON = "auction.cancel.reason";
    private static final String REASON_HINT = "请回复 1 至 1000 字的取消原因，或发送 /cancel 退出。";
    private static final Set<String> STATUSES = Set.of("SCHEDULED", "ACTIVE", "SETTLED", "CANCELLED");

    private final AuctionOpsPort auctions;
    private final AuctionCards cards;
    private final BotConversationStore conversations;
    private final TelegramApiClient api;

    AuctionCommandHandler(AuctionOpsPort auctions, AuctionCards cards, BotConversationStore conversations,
            TelegramApiClient api) {
        this.auctions = auctions;
        this.cards = cards;
        this.conversations = conversations;
        this.api = api;
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> commands() {
        return Set.of("auctions", "auction");
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> callbackActions() {
        return Set.of(AuctionCards.PAGE, AuctionCards.DETAIL, AuctionCards.PREPARE, AuctionCards.CONFIRM);
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> conversationSteps() {
        return Set.of(CANCEL_REASON);
    }

    /** 查询首屏或指定场次，非法的筛选条件和标识在访问端口前拒绝。 */
    @Override
    public void handleCommand(BotCommandContext context) {
        TelegramOperator operator = requireAdmin(context.operator());
        TelegramText response = switch (context.command()) {
            case "auctions" -> cards.page(operator, status(context.arguments()), 0);
            case "auction" -> cards.detail(operator, auctionId(context.arguments()));
            default -> throw new BusinessException("请使用 /auctions 或 /auction 场次ID");
        };
        api.sendMessage(operator.telegramUserId(), response);
    }

    /**
     * 只处理服务端已认领的按钮。冲突透传给分发器，统一回复 409 和刷新提示。
     * @throws ConflictException 按钮版本失效或业务端口拒绝当前状态
     */
    @Override
    public void handleCallback(BotCallbackContext context) {
        TelegramOperator operator = requireAdmin(context.operator());
        BotCallbackAction action = context.action();
        JsonNode payload = action.payload();
        switch (action.actionType()) {
            case AuctionCards.PAGE -> api.editMessageText(context.message(), cards.page(operator,
                    payload.path("status").stringValueOpt().orElse(null), payload.path("page").intValue()));
            case AuctionCards.DETAIL -> api.sendMessage(operator.telegramUserId(),
                    cards.detail(operator, target(payload)));
            case AuctionCards.PREPARE -> prepare(operator, action);
            case AuctionCards.CONFIRM -> execute(operator, action);
            default -> throw new ConflictException("竞拍按钮已失效");
        }
    }

    /** 输入无效时保留步骤。原因有效后结束输入，必须再次点击核对过金额和人数的确认卡。 */
    @Override
    public void handleConversation(BotConversationContext context) {
        TelegramOperator operator = requireAdmin(context.operator());
        String reason = context.message().text();
        if (reason == null || reason.isBlank() || reason.length() > 1000 || reason.stripLeading().startsWith("/")) {
            api.sendMessage(operator.telegramUserId(), REASON_HINT);
            return;
        }

        conversations.clear(operator);
        JsonNode payload = context.conversation().payload();
        AuctionDetailSnapshot detail = checkedDetail(target(payload), payload.path("expectedVersion").longValue(-1));
        api.sendMessage(operator.telegramUserId(),
                cards.confirmation(operator, detail, AuctionOperation.CANCEL, reason));
    }

    /** 取消的输入步骤只保留场次与原版本，避免在用户回复前冻结一份过时的退款预估。 */
    private void prepare(TelegramOperator operator, BotCallbackAction action) {
        UUID id = target(action.payload());
        long version = expectedVersion(action);
        AuctionOperation operation = operation(action);
        if (operation == AuctionOperation.CANCEL) {
            if (conversations.findActive(operator).isPresent()) {
                throw new ConflictException("请先完成当前对话或发送 /cancel 退出");
            }
            ObjectNode payload = JsonNodeFactory.instance.objectNode()
                    .put("auctionId", id.toString()).put("expectedVersion", version);
            api.sendMessage(operator.telegramUserId(), "紧急取消场次 " + id + "\n" + REASON_HINT);
            conversations.save(operator, new BotConversation(CANCEL_REASON, payload));
            return;
        }
        AuctionDetailSnapshot detail = checkedDetail(id, version);
        api.sendMessage(operator.telegramUserId(), cards.confirmation(operator, detail, operation, null));
    }

    /** 提交确认卡上的版本，回执只采用业务事务实际返回的状态、退款人数与积分。 */
    private void execute(TelegramOperator operator, BotCallbackAction action) {
        UUID id = target(action.payload());
        long version = expectedVersion(action);
        String receipt = switch (operation(action)) {
            case ACTIVATE -> changeReceipt(auctions.activate(id, version, operator.actor()));
            case SETTLE -> changeReceipt(auctions.settleNow(id, version, operator.actor()));
            case CANCEL -> {
                String reason = action.payload().path("reason").stringValueOpt()
                        .orElseThrow(() -> new ConflictException("缺少取消原因"));
                AuctionCancellationSnapshot result = auctions.cancel(id, version, reason, operator.actor());
                yield "场次 %s 已取消 · %s · 版本 %d\n实际退款 %d 人，共 %d 积分。".formatted(
                        result.auctionId(), result.status(), result.version(),
                        result.refundedCount(), result.refundedPointsTotal());
            }
        };
        api.sendMessage(operator.telegramUserId(), receipt);
    }

    private AuctionDetailSnapshot checkedDetail(UUID id, long expectedVersion) {
        AuctionDetailSnapshot detail = auctions.auctionDetail(id);
        if (detail.version() != expectedVersion) {
            throw new ConflictException("场次版本已变化");
        }
        return detail;
    }

    private static String changeReceipt(AuctionChangeSnapshot result) {
        return "场次 %s 操作成功 · %s · 版本 %d".formatted(result.auctionId(), result.status(), result.version());
    }

    private static TelegramOperator requireAdmin(TelegramOperator operator) {
        if (!operator.actor().hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("仅管理员可管理竞拍场次");
        }
        return operator;
    }

    private static @Nullable String status(String argument) {
        if (argument.isEmpty()) {
            return null;
        }
        String status = argument.toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(status)) {
            throw new BusinessException("用法 /auctions [SCHEDULED|ACTIVE|SETTLED|CANCELLED]");
        }
        return status;
    }

    private static UUID auctionId(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (id.toString().equalsIgnoreCase(value)) {
                return id;
            }
        } catch (IllegalArgumentException invalid) {
            // 不将可能含有私人信息的命令原文带入错误回复。
        }
        throw new BusinessException("请在 /auction 后填写完整的场次 UUID");
    }

    private static UUID target(JsonNode payload) {
        return auctionId(payload.path("auctionId").stringValue(""));
    }

    private static long expectedVersion(BotCallbackAction action) {
        if (action.expectedVersion() == null) {
            throw new ConflictException("竞拍按钮缺少版本");
        }
        return action.expectedVersion();
    }

    private static AuctionOperation operation(BotCallbackAction action) {
        return AuctionOperation.valueOf(action.payload().path("operation").stringValue());
    }
}
