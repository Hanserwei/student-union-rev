package com.studentunion.telegrambot.handler.catalog;

import java.util.Set;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.telegrambot.client.TelegramApiException;
import com.studentunion.telegrambot.client.TelegramMessage;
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
import com.studentunion.telegrambot.state.BotNavigation;

/** 车库运营仅限管理员。命令、回调和后续回复均基于分发器本次提供的身份独立鉴权。 */
@Component
final class CatalogCommandHandler implements BotCommandHandler {
    private static final String SEARCH_STEP = "catalog.search.input";
    private static final String REASON_STEP = "catalog.listing.unpublish.reason";
    private static final String REASON_HINT = "请回复 1–500 字的非空白下架原因，或发送 /cancel 取消。";
    private static final String VERSION = "expectedVersion";

    private final BotCardPresenter presenter;
    private final BotConversationRepository conversations;
    private final ListingCommandService listings;
    private final CollectionCommandService collections;

    CatalogCommandHandler(BotCardPresenter presenter, BotConversationRepository conversations,
            ListingCommandService listings,
            CollectionCommandService collections) {
        this.presenter = presenter;
        this.conversations = conversations;
        this.listings = listings;
        this.collections = collections;
    }

    /** 注册管理命令，不占用审核队列的路由。 */
    @Override
    public Set<String> commands() {
        return Set.of("listing", "avail", "collections");
    }

    /** 导航和一次性写入分开路由。 */
    @Override
    public Set<String> callbackActions() {
        return Set.of(BotNavigation.LISTINGS, BotNavigation.FIND_LISTING, ListingTarget.DETAIL,
                ListingCommandService.AVAILABILITY, ListingCommandService.PUBLISH,
                ListingCommandService.UNPUBLISH, ListingCommandService.CONFIRM_UNPUBLISH, CollectionPage.PAGE,
                CollectionPage.TOGGLE);
    }

    /** 检索输入和下架原因不能混用。 */
    @Override
    public Set<String> conversationSteps() {
        return Set.of(SEARCH_STEP, REASON_STEP);
    }

    /** 非管理员在检索之前得到拒绝提示，避免暴露档案或专区是否存在。 */
    @Override
    public void handleCommand(BotCommandContext context) {
        TelegramOperator operator = context.operator();
        if (!allowed(operator)) {
            return;
        }
        TelegramText result = switch (context.command()) {
            case "listing" -> listings.search(operator, context.arguments());
            case "avail" -> listings.availability(operator, context.arguments());
            case "collections" -> collections.firstPage(operator, context.arguments());
            default -> throw new BusinessException("无法识别车库指令");
        };
        CityCode scope = "collections".equals(context.command()) && context.arguments().matches(CityCode.REGEX)
                ? new CityCode(context.arguments())
                : null;
        presenter.show(operator, null, result, () -> listings.banner(scope));
    }

    /** 只使用服务端动作中的目标与原始版本，忽略 Telegram 原消息中的业务文本。 */
    @Override
    public void handleCallback(BotCallbackContext context) {
        TelegramOperator operator = context.operator();
        if (!allowed(operator)) {
            return;
        }
        BotCallbackAction action = context.action();
        JsonNode payload = action.payload();
        if (ListingCommandService.UNPUBLISH.equals(action.actionType())) {
            beginUnpublish(operator, context.message(), ListingTarget.from(payload), version(action));
            return;
        }
        if (ListingCommandService.CONFIRM_UNPUBLISH.equals(action.actionType())) {
            BotConfirmation.claim(conversations, context);
        }
        if (CollectionPage.TOGGLE.equals(action.actionType())) {
            presenter.refreshOnConflict(context, CollectionPage.from(payload).open());
        } else if (action.expectedVersion() != null) {
            presenter.refreshOnConflict(context, ListingTarget.from(payload).detail());
        }
        TelegramText result = switch (action.actionType()) {
            case BotNavigation.LISTINGS -> listings.latest(operator, payload.path("page").intValue(0));
            case BotNavigation.FIND_LISTING -> {
                conversations.save(operator,
                        BotConversationContext.prompted(new BotConversation(SEARCH_STEP, payload), context.message()));
                yield CatalogReplies.text("搜索档案\n请直接发送档案编号或花名，无需输入命令。");
            }
            case ListingTarget.DETAIL -> listings.detail(operator, ListingTarget.from(payload));
            case ListingCommandService.AVAILABILITY -> listings.changeAvailability(operator,
                    ListingTarget.from(payload), version(action),
                    AvailabilityStatus.valueOf(payload.required("availabilityStatus").asString()));
            case ListingCommandService.PUBLISH ->
                listings.publish(operator, ListingTarget.from(payload), version(action));
            case ListingCommandService.CONFIRM_UNPUBLISH -> listings.unpublish(operator, ListingTarget.from(payload),
                    version(action), OperatorText.requireReason(payload.path("reason").stringValue(null)));
            case CollectionPage.PAGE -> collections.page(operator, payload);
            case CollectionPage.TOGGLE -> collections.toggle(operator, payload, version(action));
            default -> throw new BusinessException("车库按钮已失效，请重新查询");
        };
        switch (action.actionType()) {
            case BotNavigation.LISTINGS, ListingCommandService.AVAILABILITY, ListingCommandService.PUBLISH,
                    ListingCommandService.CONFIRM_UNPUBLISH ->
                presenter.show(operator, context.message(), result, () -> listings.banner(null));
            case CollectionPage.PAGE, CollectionPage.TOGGLE -> presenter.show(operator, context.message(), result,
                    () -> listings.banner(CollectionPage.from(payload).filter()));
            default -> presenter.show(operator, context.message(), result);
        }
    }

    /** 理由只用于签发确认卡，误发的普通文本不能直接改变档案状态。 */
    @Override
    public void handleConversation(BotConversationContext context) {
        TelegramOperator operator = context.operator();
        if (!allowed(operator)) {
            conversations.clear(operator);
            return;
        }
        if (SEARCH_STEP.equals(context.conversation().stepType())) {
            String keyword = OperatorText.keyword(context.message().text());
            TelegramText matches = listings.candidates(operator, keyword);
            conversations.clear(operator);
            presenter.show(operator, context.panel(), matches);
            return;
        }
        String reason = context.message().text();
        if (reason == null || OperatorText.invalidReason(reason)) {
            presenter.show(operator, context.panel(), REASON_HINT);
            return;
        }

        JsonNode payload = context.conversation().payload();
        TelegramText confirmation = listings.confirmUnpublish(operator, ListingTarget.from(payload),
                payload.required(VERSION).longValue(), reason.strip(), conversations);
        presenter.show(operator, context.panel(), confirmation);
    }

    /** 按钮可以在其他步骤期间被点击，不能让新的目标覆盖正在等待输入的操作。 */
    private void beginUnpublish(TelegramOperator operator, TelegramMessage original, ListingTarget target,
            long expectedVersion) {
        if (conversations.findActive(operator).isPresent()) {
            presenter.show(operator, null, "已有未完成的对话，请先完成或用 /cancel 取消，再重新选择档案。");
            return;
        }
        var step = new BotConversation(REASON_STEP, target.payload().put(VERSION, expectedVersion));
        conversations.save(operator, BotConversationContext.prompted(step, original));
        try {
            String prompt = "下架档案 " + target.label() + "（版本 " + expectedVersion + "）\n" + REASON_HINT;
            presenter.show(operator, original, CatalogReplies.text(prompt));
        } catch (TelegramApiException failure) {
            // 分发器会确认发送失败的更新，不能遗留一个操作者可能从未看见的待输入步骤。
            conversations.clear(operator);
            throw failure;
        }
    }

    private boolean allowed(TelegramOperator operator) {
        if (operator.actor().hasRole(ActorRole.ADMIN)) {
            return true;
        }
        presenter.show(operator, null, "无权限操作车库档案或专区，仅限管理员。");
        return false;
    }

    private static long version(BotCallbackAction action) {
        if (action.expectedVersion() == null) {
            throw new BusinessException("按钮缺少版本，请刷新详情后重试");
        }
        return action.expectedVersion();
    }
}
