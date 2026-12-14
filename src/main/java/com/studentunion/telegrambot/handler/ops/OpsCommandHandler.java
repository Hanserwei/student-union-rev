package com.studentunion.telegrambot.handler.ops;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.media.api.MediaJobBrief;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.media.api.MediaPurgeSnapshot;
import com.studentunion.media.api.MediaStatsSnapshot;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.shared.system.PublicationMetadata;
import com.studentunion.shared.system.PublicationOverview;
import com.studentunion.shared.system.resubmission.FailedResubmissionResult;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCommitActions;

/** 管理员的事件与媒体运维入口。按当前请求同步执行，使事件审计能取得分发器绑定的站内主体和请求号。 */
@Component
final class OpsCommandHandler implements BotCommandHandler {
    private static final String REASON_HINT = "请回复 1 至 500 字的操作原因，或发送 /cancel 退出。";
    private static final int PURGE_LIMIT = 50;

    private final ModulithEventOpsService events;
    private final MediaOpsPort media;
    private final OpsPanels panels;
    private final OpsReasonStep reasons;
    private final BotCardPresenter presenter;

    OpsCommandHandler(ModulithEventOpsService events, MediaOpsPort media, OpsPanels panels,
            OpsReasonStep reasons, BotCardPresenter presenter) {
        this.events = events;
        this.media = media;
        this.panels = panels;
        this.reasons = reasons;
        this.presenter = presenter;
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> commands() {
        return Set.of("ops");
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> callbackActions() {
        return Set.of(OpsPanels.EVENTS, OpsPanels.MEDIA, OpsPanels.RESUBMIT,
                OpsPanels.RESUBMIT_FAILED, OpsPanels.RETRY, OpsPanels.PURGE, OpsReasonStep.CONFIRM);
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> conversationSteps() {
        return Set.of(OpsReasonStep.STEP);
    }

    /** 默认打开事件健康面板，两块面板都可原地切换或刷新。 */
    @Override
    public void handleCommand(BotCommandContext context) {
        TelegramOperator operator = requireAdmin(context.operator());
        showEvents(operator, null);
    }

    /** 只在最终确认时执行写入，原面板上的操作按钮只能发起理由输入。 */
    @Override
    public void handleCallback(BotCallbackContext context) {
        TelegramOperator operator = requireAdmin(context.operator());
        BotCallbackAction action = context.action();
        switch (action.actionType()) {
            case OpsPanels.EVENTS -> showEvents(operator, context.message());
            case OpsPanels.MEDIA -> {
                MediaStatsSnapshot stats = media.stats(null);
                presenter.show(operator, context.message(), panels.media(operator, stats),
                        () -> panels.banner(events.stats(), stats));
            }
            case OpsReasonStep.CONFIRM -> {
                reasons.claimConfirmation(context);
                // 只有重投和物理清理含独立提交点。任务重置随按钮、步骤、更新收据与审计一起回滚。
                switch (action.payload().required("operation").asString()) {
                    case OpsPanels.RETRY -> execute(context);
                    case OpsPanels.RESUBMIT, OpsPanels.RESUBMIT_FAILED, OpsPanels.PURGE ->
                        BotCommitActions.independent(() -> execute(context));
                    default -> throw new ConflictException("运维请求已失效");
                }
            }
            default -> reasons.begin(context, prompt(action) + "\n" + REASON_HINT);
        }
    }

    /**
     * 事件重投在审计前已认领发布，必须先校验原因。活跃对话优先于命令，避免把误发指令当作写入授权。
     * @throws ConflictException 请求已被认领或目标已不允许该操作
     */
    @Override
    public void handleConversation(BotConversationContext context) {
        TelegramOperator operator = requireAdmin(context.operator());
        String reason = context.message().text();
        if (reason == null || OperatorText.invalidReason(reason)) {
            presenter.show(operator, context.panel(), REASON_HINT);
            return;
        }

        BotCallbackAction action = reasons.operation(context);
        String impact = prompt(action);
        BotCallbackAction pending = reasons.confirm(operator, action, reason.strip());
        InlineKeyboardButton button = presenter.button(operator, "确认执行", pending);
        var keyboard = new InlineKeyboardMarkup(List.of(List.of(button)));
        presenter.show(operator, context.panel(),
                new TelegramText(impact + "\n原因已收录，确认后执行。发送 /cancel 可取消。", null, keyboard));
    }

    private void showEvents(TelegramOperator operator, @Nullable TelegramMessage original) {
        PublicationOverview overview = events.overview();
        presenter.show(operator, original, panels.events(operator, overview),
                () -> panels.banner(overview.stats(), media.stats(null)));
    }

    /** 先校验已认领确认卡的理由和动作，避免运维任务执行后才因审计失败报错。 */
    private void execute(BotCallbackContext context) {
        TelegramOperator operator = context.operator();
        BotCallbackAction confirmation = context.action();
        String reason = OperatorText.requireReason(confirmation.payload().path("reason").stringValue(null));
        var action = new BotCallbackAction(confirmation.payload().required("operation").asString(),
                confirmation.payload().required("target"), null, null);
        String receipt = switch (action.actionType()) {
            case OpsPanels.RESUBMIT -> {
                PublicationMetadata event = events.resubmit(target(action), reason);
                yield "已受理事件重投 %s，当前状态 %s。".formatted(event.id(), event.status());
            }
            case OpsPanels.RESUBMIT_FAILED -> resubmitFailed(reason);
            case OpsPanels.RETRY -> {
                MediaJobBrief job = media.retryJob(target(action), reason, operator.actor());
                yield "已重试任务 %s，当前状态 %s。".formatted(job.jobId(), job.status());
            }
            case OpsPanels.PURGE -> {
                MediaPurgeSnapshot result = media.purgeExpired(PURGE_LIMIT, true, reason, operator.actor());
                yield "已销毁过期凭证 %d 份、孤立凭证 %d 份。%s".formatted(
                        result.purgedExpiredCount(), result.purgedOrphanCount(),
                        result.hasMoreExpired() || result.hasMoreOrphans() ? "仍有待清理凭证，请刷新后继续。" : "");
            }
            default -> throw new ConflictException("运维请求已失效");
        };
        presenter.show(operator, context.message(), new TelegramText(receipt, null, null),
                context.message().hasPhoto() ? () -> panels.banner(events.stats(), media.stats(null)) : null);
    }

    /**
     * 服务按最早失败记录分批认领。只在本批全部受理且积压相应减少时继续，
     * 防止无法解码或立即再次失败的队首事件被反复重投。
     */
    private String resubmitFailed(String reason) {
        long remaining = events.stats().failedCount();
        long matched = 0;
        long accepted = 0;
        FailedResubmissionResult batch;
        do {
            batch = events.resubmitFailed(0, reason);
            BotCommitActions.checkpoint();
            matched += batch.matchedCount();
            accepted += batch.resubmittedCount();
            if (!batch.hasMore() || batch.matchedCount() == 0 || batch.resubmittedCount() < batch.matchedCount()) {
                break;
            }
            long current = events.stats().failedCount();
            if (current > remaining - batch.matchedCount()) {
                break;
            }
            remaining = current;
        } while (remaining > 0);
        boolean needsReview = accepted < matched || (batch.hasMore() && remaining > 0);
        return "失败事件选中 %d 条，实际受理重投 %d 条。%s".formatted(matched, accepted,
                needsReview ? "部分记录未受理或仍有积压，请刷新后核对。" : "");
    }

    private static String prompt(BotCallbackAction action) {
        return switch (action.actionType()) {
            case OpsPanels.RESUBMIT -> "即将重投事件 " + target(action);
            case OpsPanels.RESUBMIT_FAILED -> "即将分批重投全部失败事件。";
            case OpsPanels.RETRY -> "即将重试失败任务 " + target(action);
            case OpsPanels.PURGE -> "即将销毁过期及孤立凭证，每类最多 %d 份，无法撤销。".formatted(PURGE_LIMIT);
            default -> throw new ConflictException("运维按钮已失效");
        };
    }

    private static UUID target(BotCallbackAction action) {
        return UUID.fromString(action.payload().path("id").stringValue());
    }

    private static TelegramOperator requireAdmin(TelegramOperator operator) {
        if (!operator.actor().hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("仅管理员可使用运维面板");
        }
        return operator;
    }
}
