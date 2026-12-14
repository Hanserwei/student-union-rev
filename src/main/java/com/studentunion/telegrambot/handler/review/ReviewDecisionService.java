package com.studentunion.telegrambot.handler.review;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.handler.review.query.ReviewQueryService;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;

/** 驳回和紧急撤销共用先填写理由、再明确确认的流程。整个流程保留首次阅读的版本。 */
@Component
final class ReviewDecisionService {
    static final String VERSION = "review.listing.version";
    static final String INPUT = "review.reason.input";
    static final String CONFIRMATION = "review.reason.confirm";
    // 已签发的按钮会跨部署存活，保留原编号与显示顺序，停用的编号 0 不得映射到其他理由。
    private static final String RETIRED_REASON = "成年资格证明不足";
    private static final Map<Integer, String> PRESETS = new TreeMap<>(Map.of(
            1, "发布授权不完整",
            2, "报告内容与凭证不符"));

    private final ReviewQueryService queries;
    private final ReviewCards cards;
    private final BotConversationRepository conversations;
    private final ReportOpsPort reports;
    private final CatalogOpsPort catalog;

    ReviewDecisionService(ReviewQueryService queries, ReviewCards cards,
            BotConversationRepository conversations, ReportOpsPort reports, CatalogOpsPort catalog) {
        this.queries = queries;
        this.cards = cards;
        this.conversations = conversations;
        this.reports = reports;
        this.catalog = catalog;
    }

    /** 点击其他历史按钮不能覆盖尚未完成的输入步骤，包括其他处理器启动的对话。 */
    TelegramText click(BotCallbackContext context, ReviewAction action) {
        TelegramOperator operator = context.operator();
        BotCallbackAction button = context.action();
        if (action == ReviewAction.CONFIRM) {
            return submit(operator, button);
        }
        JsonNode data = button.payload();
        CityCode city = new CityCode(data.required("city").asString());
        UUID id = UUID.fromString(data.required("id").asString());
        queries.requireCity(operator.actor(), city);
        if (conversations.findActive(operator).isPresent()) {
            throw new BusinessException("请先完成当前对话或发送 /cancel 取消");
        }
        if (action == ReviewAction.REVOKE_PUBLIC_LISTING) {
            conversations.save(operator, BotConversationContext
                    .prompted(new BotConversation(VERSION, ReviewKeyboard.target(city, id)), context.message()));
            return cards.versionPrompt(operator, city, id);
        }
        Long version = button.expectedVersion();
        if (version == null) {
            throw expired();
        }
        ReviewAction operation = action == ReviewAction.PRESET || action == ReviewAction.CUSTOM
                ? ReviewAction.REJECT
                : action;
        var decision = new ReviewDecision(operation, city, id, version);
        return switch (action) {
            case REJECT -> presets(operator, decision);
            case PRESET -> {
                String reason = PRESETS.get(data.required("preset").asInt());
                if (reason == null) {
                    throw expired();
                }
                yield confirm(operator, decision, reason);
            }
            case CUSTOM, REVOKE_REPORT, REVOKE_LISTING -> requestReason(operator, context.message(), decision);
            default -> throw expired();
        };
    }

    /** 只有纯文字理由可以推进步骤，误发命令或附件时保留原步骤供重试。 */
    TelegramText reply(BotConversationContext context) {
        TelegramOperator operator = context.operator();
        BotConversation conversation = context.conversation();
        JsonNode data = conversation.payload();
        CityCode city = new CityCode(data.required("city").asString());
        requireActiveCity(operator, city);
        if (VERSION.equals(conversation.stepType())) {
            UUID id = UUID.fromString(data.required("id").asString());
            long version = readVersion(context);
            return requestReason(operator, context.panel(),
                    new ReviewDecision(ReviewAction.REVOKE_PUBLIC_LISTING, city, id, version));
        }
        if (!INPUT.equals(conversation.stepType())) {
            throw new BusinessException("请点击确认按钮或发送 /cancel 取消");
        }
        String reason = OperatorText.requireReason(context.message().text());
        return confirm(operator, ReviewDecision.restore(data), reason);
    }

    /** 公开引用没有版本，只接受操作员从受限的 Web 审核详情读到的非负整数，绝不填充默认版本。 */
    private static long readVersion(BotConversationContext context) {
        String text = context.message().text();
        String value = text == null ? "" : text.strip();
        if (value.matches("[0-9]{1,19}")) {
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException overflow) {
                // 超过有符号长整型上限的输入与格式错误处理一致。
            }
        }
        throw new BusinessException("请填写 Web 后台显示的非负整数版本号，发送 /cancel 可取消");
    }

    private TelegramText presets(TelegramOperator operator, ReviewDecision decision) {
        ReviewKeyboard keyboard = cards.keyboard(operator);
        PRESETS.forEach((id, reason) -> keyboard.add(reason, ReviewAction.PRESET,
                decision.target().put("preset", id), decision.version()));
        keyboard.add("自定义理由", ReviewAction.CUSTOM, decision.target(), decision.version());
        keyboard.back(decision.city());
        return keyboard.message(decision.summary() + "\n请选择驳回理由，确认后才会提交。");
    }

    private TelegramText requestReason(TelegramOperator operator, @Nullable TelegramMessage original,
            ReviewDecision decision) {
        conversations.save(operator,
                BotConversationContext.prompted(new BotConversation(INPUT, decision.snapshot()), original));
        return new TelegramText(decision.summary() + "\n请回复 1 至 500 字的文字理由，勿包含联系方式、链接或私密信息。"
                + "\n下一步将请您确认，发送 /cancel 可取消。", null, null);
    }

    /** 自由文本只进入可清理的对话，按钮仅携带本次确认标识，避免取消后旧按钮提交另一次输入。 */
    private TelegramText confirm(TelegramOperator operator, ReviewDecision decision, String reason) {
        String confirmation = UUID.randomUUID().toString();
        ReviewKeyboard keyboard = cards.keyboard(operator);
        keyboard.add("确认" + decision.label(), ReviewAction.CONFIRM,
                decision.target().put("confirmation", confirmation)
                        .put("listing", decision.action() == ReviewAction.REVOKE_LISTING
                                || decision.action() == ReviewAction.REVOKE_PUBLIC_LISTING),
                decision.version());
        conversations.save(operator, new BotConversation(CONFIRMATION,
                decision.snapshot().put("confirmation", confirmation).put("reason", reason).put("reasonVersion", 2)));
        String effect = switch (decision.action()) {
            case REJECT -> "提交人将看到此理由。";
            case REVOKE_REPORT -> "报告将停止公开并取消置顶。";
            case REVOKE_LISTING, REVOKE_PUBLIC_LISTING -> "档案将同步下架。";
            default -> throw expired();
        };
        return keyboard.message(decision.summary() + "\n理由已收录。\n" + effect + "发送 /cancel 可取消。");
    }

    /** 认领按钮后仍需核对未被取消的对话、原版本和本轮授权。冲突只能重新查看，不自动重试写入。 */
    private TelegramText submit(TelegramOperator operator, BotCallbackAction button) {
        if (button.expectedVersion() == null) {
            throw expired();
        }
        JsonNode data = button.payload();
        JsonNode saved = conversations.findActive(operator)
                .filter(step -> CONFIRMATION.equals(step.stepType()))
                .map(BotConversation::payload)
                .filter(snapshot -> snapshot.required("confirmation").equals(data.required("confirmation")))
                .filter(snapshot -> snapshot.required("city").equals(data.required("city")))
                .filter(snapshot -> snapshot.required("id").equals(data.required("id")))
                .filter(snapshot -> snapshot.required("version").asLong() == button.expectedVersion())
                .orElseThrow(ReviewDecisionService::expired);
        ReviewDecision decision = ReviewDecision.restore(saved);
        requireActiveCity(operator, decision.city());
        conversations.clear(operator);
        String reason = OperatorText.requireReason(saved.path("reason").stringValue(null));
        // 旧步骤没有记录来源，同文自填与已停用预设无法区分。只让该旧文案重新确认，保留其他自填理由。
        if (decision.action() == ReviewAction.REJECT && !saved.has("reasonVersion") && RETIRED_REASON.equals(reason)) {
            throw expired();
        }
        try {
            execute(operator.actor(), decision, reason);
        } catch (ConflictException | OptimisticLockingFailureException conflict) {
            ReviewKeyboard keyboard = cards.keyboard(operator);
            ReviewAction refresh = switch (decision.action()) {
                case REVOKE_LISTING, REVOKE_PUBLIC_LISTING -> ReviewAction.LISTING;
                default -> ReviewAction.REPORT;
            };
            keyboard.add(BotCardPresenter.REFRESH, refresh, decision.target(),
                    null);
            return keyboard.message("操作冲突（409），请刷新摘要并核对最新状态。");
        }
        return new TelegramText(decision.label() + "已完成\n" + decision.id(), null, null);
    }

    /** 公开档案引用没有版本，须复核公开资格；所有决定的最终版本检查和审计由相应业务端口负责。 */
    private void execute(CurrentUser actor, ReviewDecision decision, String reason) {
        CityCode city = decision.city();
        UUID id = decision.id();
        long version = decision.version();
        switch (decision.action()) {
            case REJECT -> reports.rejectReport(actor, city, id, version, reason);
            case REVOKE_REPORT -> reports.revokeReport(actor, city, id, version, reason);
            case REVOKE_LISTING, REVOKE_PUBLIC_LISTING -> {
                if (decision.action() == ReviewAction.REVOKE_PUBLIC_LISTING) {
                    queries.requirePublished(actor, city, id);
                }
                catalog.revokeListingVerification(actor, city, id, version, reason);
            }
            default -> throw expired();
        }
    }

    private void requireActiveCity(TelegramOperator operator, CityCode city) {
        try {
            queries.requireCity(operator.actor(), city);
        } catch (ForbiddenException denied) {
            conversations.clear(operator);
            throw denied;
        }
    }

    private static BusinessException expired() {
        return new BusinessException("该审核操作已失效，请重新查看摘要");
    }
}
