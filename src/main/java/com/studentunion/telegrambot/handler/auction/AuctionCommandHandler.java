package com.studentunion.telegrambot.handler.auction;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.dao.OptimisticLockingFailureException;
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
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotConfirmation;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;

/** 竞拍应急入口。每轮都使用分发器刚核验的管理员身份，只有二次确认按钮可以提交场次变更。 */
@Component
final class AuctionCommandHandler implements BotCommandHandler {
    private static final String REASON = "auction.reason";
    private static final String REASON_HINT = "请回复 1 至 500 字的%s，或发送 /cancel 退出。";
    private static final Set<String> STATUSES = Set.of("SCHEDULED", "ACTIVE", "SETTLED", "CANCELLED");

    private final AuctionOpsPort auctions;
    private final AuctionCards cards;
    private final BotConversationRepository conversations;
    private final BotCardPresenter presenter;

    AuctionCommandHandler(AuctionOpsPort auctions, AuctionCards cards, BotConversationRepository conversations,
            BotCardPresenter presenter) {
        this.auctions = auctions;
        this.cards = cards;
        this.conversations = conversations;
        this.presenter = presenter;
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
        return Set.of(REASON);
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
        presenter.show(operator, null, response, cards::banner);
    }

    /**
     * 只处理服务端已认领的按钮，写入冲突后只签发只读刷新入口。
     * @throws ConflictException 按钮版本失效或业务端口拒绝当前状态
     */
    @Override
    public void handleCallback(BotCallbackContext context) {
        TelegramOperator operator = requireAdmin(context.operator());
        BotCallbackAction action = context.action();
        JsonNode payload = action.payload();
        switch (action.actionType()) {
            case AuctionCards.PAGE -> presenter.show(operator, context.message(), cards.page(operator,
                    payload.path("status").stringValueOpt().orElse(null), payload.path("page").intValue(0)),
                    cards::banner);
            case AuctionCards.DETAIL -> presenter.show(operator, context.message(),
                    cards.detail(operator, target(payload)));
            case AuctionCards.PREPARE -> prepare(context);
            case AuctionCards.CONFIRM -> {
                BotConfirmation.claim(conversations, context);
                presenter.refreshOnConflict(context, cards.refresh(target(payload)));
                try {
                    var receipt = new TelegramText(execute(operator, action), null, null);
                    presenter.show(operator, context.message(), receipt,
                            context.message().hasPhoto() ? cards::banner : null);
                } catch (ConflictException | OptimisticLockingFailureException conflict) {
                    presenter.show(operator, context.message(), cards.conflict(operator, target(payload)));
                }
            }
            default -> throw new ConflictException("竞拍按钮已失效");
        }
    }

    /** 输入无效时保留步骤。原因有效后结束输入，必须再次点击核对过金额和人数的确认卡。 */
    @Override
    public void handleConversation(BotConversationContext context) {
        TelegramOperator operator = requireAdmin(context.operator());
        JsonNode payload = context.conversation().payload();
        AuctionOperation operation = AuctionOperation.valueOf(payload.required("operation").asString());
        String reason = context.message().text();
        if (reason == null || OperatorText.invalidReason(reason)) {
            presenter.show(operator, context.panel(), reasonHint(operation));
            return;
        }

        UUID id = target(payload);
        try {
            AuctionDetailSnapshot detail = checkedDetail(id, payload.path("expectedVersion").longValue(-1));
            presenter.show(operator, context.panel(),
                    cards.confirmation(operator, detail, operation, reason.strip(), conversations));
        } catch (ConflictException conflict) {
            conversations.clear(operator);
            presenter.show(operator, context.panel(), cards.conflict(operator, id));
        }
    }

    /** 仅保存操作、场次与原版本。收到理由后复核当前资格和退款预估，避免覆盖期间的出价。 */
    private void prepare(BotCallbackContext context) {
        TelegramOperator operator = context.operator();
        BotCallbackAction action = context.action();
        if (conversations.findActive(operator).isPresent()) {
            throw new ConflictException("请先完成当前对话或发送 /cancel 退出");
        }
        UUID id = target(action.payload());
        AuctionOperation operation = operation(action);
        ObjectNode payload = JsonNodeFactory.instance.objectNode().put("auctionId", id.toString())
                .put("operation", operation.name()).put("expectedVersion", expectedVersion(action));
        presenter.show(operator, context.message(), operation.label() + " · " + id + "\n" + reasonHint(operation));
        conversations.save(operator,
                BotConversationContext.prompted(new BotConversation(REASON, payload), context.message()));
    }

    private static String reasonHint(AuctionOperation operation) {
        return REASON_HINT.formatted(operation == AuctionOperation.CANCEL ? "取消原因" : "操作原因");
    }

    /** 提交确认卡上的版本，回执只采用业务事务实际返回的状态、退款人数与积分。 */
    private String execute(TelegramOperator operator, BotCallbackAction action) {
        UUID id = target(action.payload());
        long version = expectedVersion(action);
        String reason = OperatorText.requireReason(action.payload().path("reason").stringValue(null));
        return switch (operation(action)) {
            case ACTIVATE -> changeReceipt(auctions.activate(id, version, reason, operator.actor()));
            case SETTLE -> changeReceipt(auctions.settleNow(id, version, reason, operator.actor()));
            case CANCEL -> {
                AuctionCancellationSnapshot result = auctions.cancel(id, version, reason, operator.actor());
                yield "场次 %s 已取消 · %s · 版本 %d\n实际退款 %d 人，共 %d 积分。".formatted(
                        result.auctionId(), result.status(), result.version(),
                        result.refundedCount(), result.refundedPointsTotal());
            }
        };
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
