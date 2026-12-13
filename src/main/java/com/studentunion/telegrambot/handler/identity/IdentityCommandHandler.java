package com.studentunion.telegrambot.handler.identity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityStatsSnapshot;
import com.studentunion.identity.api.IdentityUserBrief;
import com.studentunion.identity.api.IdentityUserFilter;
import com.studentunion.identity.api.IdentityUserSnapshot;
import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.api.IncentiveStatsSnapshot;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.banner.BannerMetric;
import com.studentunion.telegrambot.banner.BannerSpec;
import com.studentunion.telegrambot.banner.BannerTone;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotCommandHandler;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.BotTextFormatter;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotNavigation;

import static com.studentunion.telegrambot.handler.BotTextFormatter.code;
import static com.studentunion.telegrambot.handler.BotTextFormatter.escapeHtml;
import static com.studentunion.telegrambot.handler.identity.MemberAdminChat.requireAdmin;

/** 管理员会员检索及治理。详情、收集理由、确认执行分开路由，按钮不接收客户端提供的目标或版本。 */
@Component
final class IdentityCommandHandler implements BotCommandHandler {
    private static final String DETAIL = BotNavigation.MEMBER;
    private static final String SEARCH = "identity.search.input";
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
        return Set.of(BotNavigation.MEMBERS, BotNavigation.FIND_MEMBER, DETAIL, START, CONFIRM);
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> conversationSteps() {
        return Set.of(SEARCH, REASON);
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
            showDetail(operator, null, id.orElseThrow());
            return;
        }
        search(operator, null, query);
    }

    /** 只有已认领的确认按钮可以提交治理操作，读取、提示和执行均校验当前管理员。 */
    @Override
    public void handleCallback(BotCallbackContext context) {
        TelegramOperator operator = context.operator();
        requireAdmin(operator);
        BotCallbackAction action = context.action();
        switch (action.actionType()) {
            case BotNavigation.MEMBERS -> members(context);
            case BotNavigation.FIND_MEMBER ->
                chat.begin(operator, context.message(), new BotConversation(SEARCH, action.payload()),
                        "查找会员\n请直接发送用户名、昵称或 Telegram ID，无需输入命令。");
            case DETAIL -> showDetail(operator, context.message(),
                    UUID.fromString(action.payload().required("userId").stringValue()));
            case START -> {
                GovernanceRequest request = GovernanceRequest.from(action, operator);
                // 对话没有单独的版本列，等待输入期间把详情版本暂存在步骤快照中。
                ObjectNode data = request.payload().put("expectedVersion", request.expectedVersion());
                chat.requestReason(operator, context.message(), new BotConversation(REASON, data), request.summary());
            }
            case CONFIRM -> {
                chat.claimConfirmation(context);
                GovernanceRequest request = GovernanceRequest.from(action, operator);
                String reason = MemberAdminChat.reason(action.payload().path("reason").stringValue(null));
                execute(context, request, reason);
            }
            default -> throw new BusinessException("无效的会员操作，请重新查询。");
        }
    }

    /** 将原版本交回按钮的版本栏，展示实际影响并将理由留在服务端，等待管理员再次确认。 */
    @Override
    public void handleConversation(BotConversationContext context) {
        TelegramOperator operator = context.operator();
        requireAdmin(operator);
        if (SEARCH.equals(context.conversation().stepType())) {
            String keyword = OperatorText.keyword(context.message().text());
            search(operator, context.panel(), keyword);
            chat.clear(operator);
            return;
        }
        GovernanceRequest request = GovernanceRequest.from(context.conversation().payload(), operator);
        String reason = MemberAdminChat.reason(context.message().text());
        var action = new BotCallbackAction(CONFIRM, request.payload().put("reason", reason),
                request.expectedVersion(), null);
        chat.confirmReason(context, action, "请确认以下操作\n" + request.summary());
    }

    /** 命令保留唯一命中直达，交互检索始终由用户点选确认目标。 */
    private void search(TelegramOperator operator, @Nullable TelegramMessage original, String query) {
        PageResult<IdentityUserBrief> matches = identity.searchUsers(
                new IdentityUserFilter(query, null, null), CANDIDATES);
        if (matches.isEmpty()) {
            chat.send(operator, original, "未找到匹配的会员。", List.of(List.of(findButton(operator))));
        } else if (original == null && matches.totalElements() == 1) {
            showDetail(operator, null, matches.items().getFirst().userId());
        } else {
            showCandidates(operator, original, matches);
        }
    }

    /** 账号治理冲突时只能按原 UUID 重读详情，不能沿用旧理由或自动提交新版本。 */
    private void execute(BotCallbackContext context, GovernanceRequest request, String reason) {
        TelegramOperator operator = context.operator();
        ObjectNode target = JsonNodeFactory.instance.objectNode().put("userId",
                request.member().userId().toString());
        var action = new BotCallbackAction(DETAIL, target, null, null);
        chat.refreshOnConflict(context, action);
        try {
            String receipt = request.execute(identity, reason, operator.actor());
            UUID id = request.member().userId();
            chat.finishMember(context, request.member(), receipt,
                    () -> MemberAdminChat.banner(identity.userDetail(id), incentives.accountSnapshot(id)));
        } catch (ConflictException | OptimisticLockingFailureException conflict) {
            var keyboard = new InlineKeyboardMarkup(
                    List.of(List.of(chat.button(operator, BotCardPresenter.REFRESH, action))));
            chat.show(operator, context.message(), new TelegramText("账号操作冲突（409），请刷新后核对版本和状态。",
                    null, keyboard), null);
        }
    }

    /** 候选按钮只保存站内 UUID，选择后才读取余额、治理版本与授权快照。 */
    private void showCandidates(TelegramOperator operator, @Nullable TelegramMessage original,
            PageResult<IdentityUserBrief> matches) {
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        for (IdentityUserBrief user : matches.items()) {
            ObjectNode data = JsonNodeFactory.instance.objectNode().put("userId", user.userId().toString());
            var action = new BotCallbackAction(DETAIL, data, null, null);
            String label = BotTextFormatter
                    .truncate(user.username() + " · " + OperatorText.summary(user.displayName(), 128), 60);
            rows.add(List.of(chat.button(operator, label, action)));
        }
        String hint = matches.hasNext() ? "仅展示前 " + rows.size() + " 位，可缩小搜索范围。" : "";
        chat.send(operator, original, "匹配到 " + matches.totalElements() + " 位会员，请选择查看详情。" + hint, rows);
    }

    /** 全站总额沿用激励端口的大整数精度，查询候选前不读取单个账户。 */
    private void members(BotCallbackContext context) {
        TelegramOperator operator = context.operator();
        IdentityStatsSnapshot members = identity.stats();
        IncentiveStatsSnapshot balances = incentives.stats();
        var keyboard = new InlineKeyboardMarkup(List.of(List.of(findButton(operator)), List.of(chat.button(operator,
                BotCardPresenter.REFRESH, BotNavigation.to(BotNavigation.MEMBERS)))));
        String text = "会员与积分\n会员总数 %d · 已绑定 TG %d\n24h 新增 %d · 冻结积分 %s\n选择会员查看流水或调整账本。".formatted(
                members.totalUsers(), members.telegramBoundUsers(), members.newUsersLast24h(),
                balances.totalFrozenPoints());
        chat.show(operator, context.message(), new TelegramText(text, null, keyboard),
                () -> new BannerSpec("会员与积分", "全站", "管理员 · 会员与账本概况", BannerTone.INDIGO, List.of(
                        new BannerMetric("会员总数", members.totalUsers(), BannerTone.INFO),
                        new BannerMetric("已绑定 TG", members.telegramBoundUsers(), BannerTone.GOOD),
                        new BannerMetric("24h 新增", members.newUsersLast24h(), BannerTone.GOOD),
                        new BannerMetric("冻结积分", balances.totalFrozenPoints(), BannerTone.PENDING))));
    }

    private InlineKeyboardButton findButton(TelegramOperator operator) {
        return chat.button(operator, "🔍 查找会员", BotNavigation.to(BotNavigation.FIND_MEMBER));
    }

    /** 治理与账本按同一会员标识取数，图片内只出现数值和受控账号状态。 */
    private void showDetail(TelegramOperator operator, @Nullable TelegramMessage original, UUID id) {
        IdentityUserSnapshot user = identity.userDetail(id);
        IncentiveAccountSnapshot account = incentives.accountSnapshot(id);
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        var member = new MemberTarget(user.userId(), user.username());
        rows.add(List.of(chat.button(operator, "📜 最近流水", BotNavigation.to(BotNavigation.LEDGER, member.payload())),
                chat.button(operator, "💰 积分/信誉调账",
                        new BotCallbackAction(MemberAdminChat.ADJUST, member.payload(), null, null))));
        for (GovernanceOperation operation : GovernanceOperation.values()) {
            if (operation.available(user, operator)) {
                GovernanceRequest request = GovernanceRequest.of(user, operation);
                var action = new BotCallbackAction(START, request.payload(), request.expectedVersion(), null);
                rows.add(List.of(chat.button(operator, operation.label(), action)));
            }
        }
        rows.add(List.of(chat.button(operator, BotCardPresenter.REFRESH, BotNavigation.to(DETAIL, member.payload())),
                findButton(operator)));
        links.link("admin", "users", id.toString())
                .ifPresent(url -> rows.add(List.of(new InlineKeyboardButton(BotCardPresenter.CONSOLE, null, url))));
        String hint = operator.userId().equals(id) ? "\n这是你的账号，已禁用可能中断本人访问的操作。" : "";
        var card = new TelegramText(detail(user, account) + hint, "HTML", new InlineKeyboardMarkup(rows));
        chat.show(operator, original, card, () -> MemberAdminChat.banner(user, account));
    }

    private static String detail(IdentityUserSnapshot user, IncentiveAccountSnapshot account) {
        String roles = user.roles().stream().sorted().map(ActorRole::roleName).collect(Collectors.joining("、"));
        String cities = user.grantedReviewCities().isEmpty()
                ? "无"
                : user.grantedReviewCities().stream().sorted().collect(Collectors.joining("、"));
        return """
                <b>会员详情</b>
                用户名 %s · 昵称 %s
                UUID %s
                状态 %s · 版本 %d
                角色 %s
                Telegram %s · 有效会话 %d
                可用积分 %d · 冻结积分 %d · 信誉 %d
                审核分城 %s""".formatted(
                code(user.username()), escapeHtml(OperatorText.summary(user.displayName(), 48)),
                code(user.userId().toString()),
                escapeHtml(user.status()), user.version(), escapeHtml(roles),
                user.telegramBound() ? "已绑定" : "未绑定", user.activeSessionCount(),
                account.availablePoints(), account.frozenPoints(), account.reputationScore(),
                escapeHtml(BotTextFormatter.truncate(cities, 100)));
    }
}
