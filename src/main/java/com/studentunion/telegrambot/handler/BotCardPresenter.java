package com.studentunion.telegrambot.handler;

import java.awt.AWTError;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.banner.BannerCardRenderer;
import com.studentunion.telegrambot.banner.BannerProperties;
import com.studentunion.telegrambot.banner.BannerSpec;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramPhoto;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackStore;
import com.studentunion.telegrambot.state.BotCommitActions;
import com.studentunion.telegrambot.state.BotNavigation;

/** 私聊卡片的统一出口。按钮在事务内签发，图像编码、上传及消息编辑统一延迟到提交之后。 */
@Component
public final class BotCardPresenter {
    public static final String REFRESH = "↻ 刷新";
    public static final String CONSOLE = "🌐 打开管理台";
    public static final String REVIEW_CONSOLE = "🌐 打开审核台";
    private static final Logger log = LoggerFactory.getLogger(BotCardPresenter.class);

    private final TelegramApiClient api;
    private final BotCallbackStore callbacks;
    private final BannerProperties properties;
    private final BannerCardRenderer renderer;

    /** 所有处理器共享相同的发图开关及字体配置。 */
    public BotCardPresenter(TelegramApiClient api, BotCallbackStore callbacks, BannerProperties properties,
            BannerCardRenderer renderer) {
        this.api = api;
        this.callbacks = callbacks;
        this.properties = properties;
        this.renderer = renderer;
    }

    /** 首页键盘由角色菜单完整定义，不追加自指的返回行。 */
    public void home(TelegramOperator operator, @Nullable TelegramMessage original, TelegramText card,
            BannerSpec banner) {
        deliver(operator, original, card, () -> banner);
    }

    /** 纯文字提示也必须能直接退出当前步骤。 */
    public void show(TelegramOperator operator, @Nullable TelegramMessage original, String text) {
        show(operator, original, new TelegramText(text, null, null));
    }

    /** 无原消息的命令或输入新发卡片，已有照片上的提示或同图翻页只编辑配文。 */
    public void show(TelegramOperator operator, @Nullable TelegramMessage original, TelegramText card) {
        show(operator, original, card, null);
    }

    /** 仅有实时数据变化时才需要提供头图。纯文本上切换到图片面板必须新发消息。 */
    public void show(TelegramOperator operator, @Nullable TelegramMessage original, TelegramText card,
            @Nullable Supplier<BannerSpec> banner) {
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        if (card.replyMarkup() != null) {
            rows.addAll(card.replyMarkup().inlineKeyboard());
        }
        rows.add(List.of(button(operator, "← 返回首页", BotNavigation.to(BotNavigation.HOME))));
        String html = "HTML".equals(card.parseMode()) ? card.text() : BotTextFormatter.plainCard(card.text());
        deliver(operator, original, new TelegramText(html, "HTML", new InlineKeyboardMarkup(rows)), banner);
    }

    /**
     * 业务事务回滚会同时撤销其间签发的按钮。拒绝收据提交后只重建无版本的只读入口。
     * @throws IllegalArgumentException 刷新动作没有通过导航白名单校验
     */
    public void refreshOnConflict(BotCallbackContext context, BotCallbackAction refresh) {
        if (!BotNavigation.reusable(refresh)) {
            throw new IllegalArgumentException("冲突恢复只能跳转到只读页面");
        }
        TelegramOperator operator = context.operator();
        TelegramMessage original = context.message();
        BotCommitActions.onConflict(() -> {
            var keyboard = new InlineKeyboardMarkup(List.of(List.of(button(operator, REFRESH, refresh))));
            show(operator, original, new TelegramText("操作冲突（409）\n请刷新并核对最新状态，再决定是否操作。",
                    null, keyboard));
        });
    }

    /** 在服务端绑定参数，返回的键盘始终只含不透明令牌。 */
    public InlineKeyboardButton button(TelegramOperator operator, String label, BotCallbackAction action) {
        return new InlineKeyboardButton(label, callbacks.issue(operator, action), null);
    }

    /** 同级页面统一用实心圆指示当前选项。 */
    public static String tab(String label, boolean selected) {
        return selected ? "● " + label : label;
    }

    private void deliver(TelegramOperator operator, @Nullable TelegramMessage original, TelegramText card,
            @Nullable Supplier<BannerSpec> banner) {
        BotCommitActions.deliver(() -> {
            long chat = operator.telegramUserId();
            if (banner != null && properties.enabled() && photo(chat, original, card, banner)) {
                return;
            }
            if (original == null || original.hasPhoto() && (banner != null || !properties.enabled())) {
                // 切换中心失败时旧照片可能代表完全不同的指标，不能在它下面配上新中心的文字。
                api.sendMessage(chat, card);
            } else if (original.hasPhoto()) {
                api.editMessageCaption(original, card);
            } else {
                api.editMessageText(original, card);
            }
        });
    }

    /** 取数与绘图失败只影响本次展示，禁止在日志中记录原始响应、配文和操作者输入。 */
    private boolean photo(long chat, @Nullable TelegramMessage original, TelegramText card,
            Supplier<BannerSpec> banner) {
        try {
            var photo = new TelegramPhoto(renderer.render(banner.get()), "banner.png", card.text(), card.parseMode(),
                    card.replyMarkup());
            if (original != null && original.hasPhoto()) {
                api.editMessageMedia(original, photo);
            } else {
                api.sendPhoto(chat, photo);
            }
            return true;
        } catch (RuntimeException | LinkageError | InternalError | AWTError failure) {
            log.warn("Telegram 头图暂不可用，改发文字卡片，异常类型 {}", failure.getClass().getSimpleName());
            return false;
        }
    }
}
