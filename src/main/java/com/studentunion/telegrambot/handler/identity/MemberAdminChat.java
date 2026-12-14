package com.studentunion.telegrambot.handler.identity;

import java.util.List;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.api.IdentityUserSnapshot;
import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.telegrambot.banner.BannerMetric;
import com.studentunion.telegrambot.banner.BannerSpec;
import com.studentunion.telegrambot.banner.BannerTone;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotConfirmation;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;
import com.studentunion.telegrambot.state.BotConversationRepository;
import com.studentunion.telegrambot.state.BotNavigation;

/** 会员治理和调账共用的私聊交互。敏感参数仅交给服务端存储，写按钮只携带一次性令牌。 */
@Component
public final class MemberAdminChat {
    /** 会员卡指向激励处理器的调账入口，具体金额只在后续步骤中收集。 */
    public static final String ADJUST = "incentive.adjust.start";
    private static final String PROMPT = "请回复 1–500 字操作理由，勿含凭据或联系方式。发送 /cancel 可取消。";

    private final BotCardPresenter presenter;
    private final BotConversationRepository conversations;

    /** 使用分发器绑定的操作员签发按钮并保存待输入步骤。 */
    public MemberAdminChat(BotCardPresenter presenter, BotConversationRepository conversations) {
        this.presenter = presenter;
        this.conversations = conversations;
    }

    /**
     * 命令、回复和按钮均须使用本次更新的角色，不能沿用发起时的权限。
     * @throws ForbiddenException 当前操作员只有审核权限
     */
    public static void requireAdmin(TelegramOperator operator) {
        if (!operator.actor().hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("仅管理员可操作会员账号和激励");
        }
    }

    /**
     * 在写入按钮快照或发送摘要前检查理由，非法输入保留当前对话供重新填写。
     * @return 与审计长度约束一致的单行理由
     * @throws BusinessException 无正文、长度不符或疑似包含敏感信息
     */
    public static String reason(@Nullable String input) {
        if (input == null || OperatorText.invalidReason(input)) {
            throw new BusinessException(PROMPT);
        }
        return input.strip();
    }

    /**
     * 提示与输入步骤同时安排，提交后发送失败时只清除本轮步骤。
     * @throws ConflictException 当前操作员已有未完成的输入
     */
    public void requestReason(TelegramOperator operator, @Nullable TelegramMessage original, BotConversation step,
            String summary) {
        begin(operator, original, step, summary + "\n" + PROMPT);
    }

    /**
     * 打开检索或调账输入态，不覆盖其他目标的未完成对话。
     * @throws ConflictException 尚有输入未完成
     */
    public void begin(TelegramOperator operator, @Nullable TelegramMessage original, BotConversation step,
            String prompt) {
        if (conversations.findActive(operator).isPresent()) {
            throw new ConflictException("请先完成当前对话或发送 /cancel 退出");
        }
        presenter.show(operator, original, prompt);
        conversations.save(operator, BotConversationContext.prompted(step, original));
    }

    /** 用输入的金额推进同一份步骤快照，仓储按步骤标识核对并发取消。 */
    public void nextReason(BotConversationContext context, BotConversation step, String summary) {
        TelegramMessage original = context.panel();
        conversations.save(context.operator(), BotConversationContext.prompted(step, original));
        presenter.show(context.operator(), original, summary + "\n" + PROMPT);
    }

    /** 搜索到候选人后结束输入，避免后续消息被当作搜索词。 */
    void clear(TelegramOperator operator) {
        conversations.clear(operator);
    }

    /**
     * 签发按钮时推进到可取消的确认步骤，尚不执行任何业务写入。
     * @throws com.studentunion.shared.error.ConflictException 同一笔操作已签发过确认按钮
     */
    public void confirmReason(BotConversationContext context, BotCallbackAction action, String summary) {
        TelegramOperator operator = context.operator();
        BotCallbackAction pending = BotConfirmation.prepare(conversations, operator, action);
        InlineKeyboardButton confirm = button(operator, "确认执行", pending);
        send(operator, context.panel(), summary + "\n理由已收录。发送 /cancel 可取消。", List.of(List.of(confirm)));
    }

    /**
     * 会员治理、调账与补结共用一次性确认，必须先认领再调用业务端口。
     * @throws ConflictException 本轮确认已失效
     */
    public void claimConfirmation(BotCallbackContext context) {
        BotConfirmation.claim(conversations, context);
    }

    /**
     * @return 绑定当前操作员的按钮，写操作只能消费一次
     * @throws com.studentunion.shared.error.ConflictException 业务键已被其他按钮使用
     */
    public InlineKeyboardButton button(TelegramOperator operator, String label, BotCallbackAction action) {
        return presenter.button(operator, label, action);
    }

    /** 会员摘要使用统一的转义与返回入口。 */
    void send(TelegramOperator operator, @Nullable TelegramMessage original, String text,
            List<List<InlineKeyboardButton>> rows) {
        show(operator, original, new TelegramText(text, null, new InlineKeyboardMarkup(rows)), null);
    }

    /** 新发命令面板或替换发起点击的卡片。 */
    public void show(TelegramOperator operator, @Nullable TelegramMessage original, TelegramText card,
            @Nullable Supplier<BannerSpec> banner) {
        presenter.show(operator, original, card, banner);
    }

    /** 会员治理冲突后只允许按会员标识重读，原版本、操作和理由不进入新按钮。 */
    void refreshOnConflict(BotCallbackContext context, BotCallbackAction refresh) {
        presenter.refreshOnConflict(context, refresh);
    }

    /** 只允许账本数值和受控状态进入会员头图，用户名与分城仅供私聊配文使用。 */
    public static BannerSpec banner(IdentityUserSnapshot user, IncentiveAccountSnapshot account) {
        boolean active = "ACTIVE".equals(user.status());
        return new BannerSpec("会员与积分", "会员详情", "管理员 · 会员账户快照", BannerTone.INDIGO,
                List.of(new BannerMetric("可用积分", account.availablePoints(), BannerTone.GOOD),
                        new BannerMetric("冻结积分", account.frozenPoints(), BannerTone.PENDING),
                        new BannerMetric("信誉值", account.reputationScore(), BannerTone.INFO),
                        new BannerMetric("账号状态", active ? "启用" : "停用", active ? BannerTone.GOOD : BannerTone.ERROR)));
    }

    /** 确认卡来自会员图片时，提交后重读余额与账号状态，避免回执和图中的旧值矛盾。 */
    public void finishMember(BotCallbackContext context, MemberTarget member, String receipt,
            Supplier<BannerSpec> banner) {
        InlineKeyboardButton back = button(context.operator(), "← 返回会员卡",
                BotNavigation.to(BotNavigation.MEMBER, member.payload()));
        var card = new TelegramText(receipt, null, new InlineKeyboardMarkup(List.of(List.of(back))));
        show(context.operator(), context.message(), card, context.message().hasPhoto() ? banner : null);
    }

    /** 用业务回执替换原确认卡片上的一次性按钮，点击应答仍由分发器统一发送。 */
    public void finish(BotCallbackContext context, String receipt) {
        presenter.show(context.operator(), context.message(), new TelegramText(receipt, null, null));
    }
}
