package com.studentunion.telegrambot.handler.identity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityUserBrief;
import com.studentunion.identity.api.IdentityUserFilter;
import com.studentunion.identity.api.IdentityUserSnapshot;
import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.BotTextFormatter;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;

import static com.studentunion.telegrambot.handler.identity.MemberAdminChat.requireAdmin;

/** 管理员会员检索及治理。详情、收集理由、确认执行分开路由，按钮不接收客户端提供的目标或版本。 */
@Component
final class IdentityCommandHandler implements BotCommandHandler {
    private static final String DETAIL = "identity.detail";
    private static final String START = "identity.governance.start";
    private static final String REASON = "identity.governance.reason";
    private static final String CONFIRM = "identity.governance.confirm";
    private static final PageQuery CANDIDATES = PageQuery.of(0, 10);

    private final IdentityOpsPort identity;
    private final IncentiveOpsPort incentives;
    private final MemberAdminChat chat;
    private final ConsoleLinkBuilder links;

    IdentityCommandHandler(IdentityOpsPort identity, IncentiveOpsPort incentives, MemberAdminChat chat,
            ConsoleLinkBuilder links) {
        this.identity = identity;
        this.incentives = incentives;
        this.chat = chat;
        this.links = links;
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> commands() {
        return Set.of("user");
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> callbackActions() {
        return Set.of(DETAIL, START, CONFIRM);
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> conversationSteps() {
        return Set.of(REASON);
    }

    /** UUID 直接定位，其他关键词由账号端口匹配，包括已停用账号的 Telegram 编号。 */
    @Override
    public void handleCommand(BotCommandContext context) {
        TelegramOperator operator = context.operator();
        requireAdmin(operator);
        String query = context.arguments();
        if (query.isBlank()) {
            throw new BusinessException("用法 /user <用户名、UUID 或 Telegram ID>");
        }
        Optional<UUID> id = MemberTarget.parseId(query);
        if (id.isPresent()) {
            showDetail(operator, id.orElseThrow());
            return;
        }
        PageResult<IdentityUserBrief> matches = identity.searchUsers(
                new IdentityUserFilter(query, null, null), CANDIDATES);
        if (matches.isEmpty()) {
            chat.send(operator, "未找到匹配的会员。", List.of());
        } else if (matches.totalElements() == 1) {
            showDetail(operator, matches.items().getFirst().userId());
        } else {
            showCandidates(operator, matches);
        }
    }

    /** 只有已认领的确认按钮可以提交治理操作，读取、提示和执行均校验当前管理员。 */
    @Override
    public void handleCallback(BotCallbackContext context) {
        TelegramOperator operator = context.operator();
        requireAdmin(operator);
        BotCallbackAction action = context.action();
        switch (action.actionType()) {
            case DETAIL -> showDetail(operator, UUID.fromString(action.payload().required("userId").stringValue()));
            case START -> {
                GovernanceRequest request = GovernanceRequest.from(action, operator);
                // 对话没有单独的版本列，等待输入期间把详情版本暂存在步骤快照中。
                ObjectNode data = request.payload().put("expectedVersion", request.expectedVersion());
                chat.requestReason(operator, new BotConversation(REASON, data), request.summary());
            }
            case CONFIRM -> {
                GovernanceRequest request = GovernanceRequest.from(action, operator);
                String reason = MemberAdminChat.reason(action.payload().path("reason").stringValue(null));
                execute(context, request, reason);
            }
            default -> throw new BusinessException("无效的会员操作，请重新查询。");
        }
    }

    /** 将原版本交回按钮的版本栏，理由与实际影响一并展示，等待管理员再次确认。 */
    @Override
    public void handleConversation(BotConversationContext context) {
        TelegramOperator operator = context.operator();
        requireAdmin(operator);
        GovernanceRequest request = GovernanceRequest.from(context.conversation().payload(), operator);
        String reason = MemberAdminChat.reason(context.message().text());
        var action = new BotCallbackAction(CONFIRM, request.payload().put("reason", reason),
                request.expectedVersion(), null);
        chat.confirmReason(operator, action, "请确认以下操作\n" + request.summary() + "\n理由 " + reason);
    }

    /** 账号治理冲突时只能按原 UUID 重读详情，不能沿用旧理由或自动提交新版本。 */
    private void execute(BotCallbackContext context, GovernanceRequest request, String reason) {
        TelegramOperator operator = context.operator();
        try {
            chat.finish(context, request.execute(identity, reason, operator.actor()));
        } catch (ConflictException | OptimisticLockingFailureException conflict) {
            ObjectNode target = JsonNodeFactory.instance.objectNode().put("userId",
                    request.member().userId().toString());
            var action = new BotCallbackAction(DETAIL, target, null, null);
            chat.send(operator, "账号操作冲突（409），请刷新后核对版本和状态。",
                    List.of(List.of(chat.button(operator, "刷新会员", action))));
        }
    }

    /** 候选按钮只保存站内 UUID，选择后才读取余额、治理版本与授权快照。 */
    private void showCandidates(TelegramOperator operator, PageResult<IdentityUserBrief> matches) {
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        for (IdentityUserBrief user : matches.items()) {
            ObjectNode data = JsonNodeFactory.instance.objectNode().put("userId", user.userId().toString());
            var action = new BotCallbackAction(DETAIL, data, null, null);
            String label = BotTextFormatter
                    .truncate(user.username() + " · " + OperatorText.summary(user.displayName(), 128), 60);
            rows.add(List.of(chat.button(operator, label, action)));
        }
        String hint = matches.hasNext() ? "仅展示前 " + rows.size() + " 位，可缩小搜索范围。" : "";
        chat.send(operator, "匹配到 " + matches.totalElements() + " 位会员，请选择查看详情。" + hint, rows);
    }

    private void showDetail(TelegramOperator operator, UUID id) {
        IdentityUserSnapshot user = identity.userDetail(id);
        IncentiveAccountSnapshot account = incentives.accountSnapshot(id);
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        for (GovernanceOperation operation : GovernanceOperation.values()) {
            if (operation.available(user, operator)) {
                GovernanceRequest request = GovernanceRequest.of(user, operation);
                var action = new BotCallbackAction(START, request.payload(), request.expectedVersion(), null);
                rows.add(List.of(chat.button(operator, operation.label(), action)));
            }
        }
        links.link("admin", "users", id.toString())
                .ifPresent(url -> rows.add(List.of(new InlineKeyboardButton("在管理台查看会员", null, url))));
        String hint = operator.userId().equals(id) ? "\n这是你的账号，已禁用可能中断本人访问的操作。" : "";
        chat.send(operator, detail(user, account) + hint, rows);
    }

    private static String detail(IdentityUserSnapshot user, IncentiveAccountSnapshot account) {
        String roles = user.roles().stream().sorted().map(ActorRole::roleName).collect(Collectors.joining("、"));
        String cities = user.grantedReviewCities().isEmpty()
                ? "无"
                : user.grantedReviewCities().stream().sorted().collect(Collectors.joining("、"));
        return """
                会员详情
                用户名 %s · 昵称 %s
                UUID %s
                状态 %s · 版本 %d
                角色 %s
                Telegram %s · 有效会话 %d
                可用积分 %d · 冻结积分 %d · 信誉 %d
                审核分城 %s""".formatted(
                user.username(), OperatorText.summary(user.displayName(), 128), user.userId(),
                user.status(), user.version(), roles,
                user.telegramBound() ? "已绑定" : "未绑定", user.activeSessionCount(),
                account.availablePoints(), account.frozenPoints(), account.reputationScore(), cities);
    }
}
