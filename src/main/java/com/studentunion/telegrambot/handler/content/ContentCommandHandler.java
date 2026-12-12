package com.studentunion.telegrambot.handler.content;

import java.util.Set;

import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotReplies;
import com.studentunion.telegrambot.handler.OperatorText;

/** 仅为当前仍持有管理员角色的私聊操作员开放内容运营，每次按钮点击都须复核角色。 */
@Component
final class ContentCommandHandler implements BotCommandHandler {
    private final TelegramApiClient api;
    private final ContentListService lists;
    private final ReportPinControls pins;

    ContentCommandHandler(TelegramApiClient api, ContentListService lists, ReportPinControls pins) {
        this.api = api;
        this.lists = lists;
        this.pins = pins;
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> commands() {
        return Set.of("notices", "announcements", "entertainments", "report_pin");
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> callbackActions() {
        return Set.of(ContentListService.PAGE, ContentListService.CHANGE, ReportPinControls.PIN);
    }

    /**
     * 按显式城市筛选稿件或按报告 UUID 查询置顶资格。
     * @throws ForbiddenException 当前操作员没有管理权限
     * @throws BusinessException 城市代码或目标标识格式错误
     */
    @Override
    public void handleCommand(BotCommandContext context) {
        TelegramOperator operator = context.operator();
        requireAdmin(operator);
        TelegramText message = "report_pin".equals(context.command())
                ? pins.show(operator, OperatorText.requireId(context))
                : lists.show(operator, ContentPage.first(context.command(), context.arguments()), "");
        BotReplies.send(api, operator.telegramUserId(), message);
    }

    /**
     * 修改或刷新原消息，避免误点同一页已经过时的状态开关。
     * @throws ForbiddenException 当前操作员没有管理权限或报告所在城市已停用
     * @throws BusinessException 回调操作失效或缺少写入版本
     */
    @Override
    public void handleCallback(BotCallbackContext context) {
        TelegramOperator operator = context.operator();
        requireAdmin(operator);
        TelegramText message = switch (context.action().actionType()) {
            case ContentListService.PAGE -> lists.show(operator, ContentPage.restore(context.action().payload()), "");
            case ContentListService.CHANGE -> lists.change(operator, context.action());
            case ReportPinControls.PIN -> pins.change(operator, context.action());
            default -> throw new BusinessException("内容操作已失效，请重新查询");
        };
        BotReplies.edit(api, context.message(), message);
    }

    private static void requireAdmin(TelegramOperator operator) {
        if (!operator.actor().hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("仅管理员可操作内容");
        }
    }
}
