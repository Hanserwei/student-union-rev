package com.studentunion.telegrambot.handler.content;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.content.api.ContentChangeSnapshot;
import com.studentunion.content.api.ContentItemBrief;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.review.OperatorText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackStore;

/** 管理员内容列表。一次写入可能改变排序，成功和冲突后均按原筛选范围重查并重签按钮。 */
@Component
final class ContentListService {
    static final String PAGE = "content.page";
    static final String CHANGE = "content.change";
    static final String CONFLICT = "操作冲突（409），已刷新，请核对最新状态后再操作。\n";

    private final ContentOpsPort content;
    private final BotCallbackStore callbacks;
    private final ConsoleLinkBuilder console;

    ContentListService(ContentOpsPort content, BotCallbackStore callbacks, ConsoleLinkBuilder console) {
        this.content = content;
        this.callbacks = callbacks;
        this.console = console;
    }

    /** 只提交签发时的目标状态和版本。出现业务冲突或仓储乐观锁冲突时，保留页码并更新可选动作。 */
    TelegramText change(TelegramOperator operator, BotCallbackAction button) {
        ContentPage page = ContentPage.restore(button.payload());
        ContentAction action = ContentAction.valueOf(button.payload().required("action").asString());
        String notice;
        try {
            ContentChangeSnapshot result = action.apply(content, button);
            notice = action.label() + "成功，版本 " + result.version() + "。\n";
        } catch (ConflictException | OptimisticLockingFailureException conflict) {
            notice = CONFLICT;
        }
        return show(operator, page, notice);
    }

    /** 每条标题与按钮靠页内序号对应，标识前缀便于区分重名或已隐去标题的稿件。 */
    TelegramText show(TelegramOperator operator, ContentPage page, String notice) {
        PageResult<ContentItemBrief> result = page.load(content);
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        var text = new StringBuilder(notice).append(page.heading()).append(" · 共 ").append(result.totalElements())
                .append(" 条");
        int number = 0;
        for (ContentItemBrief item : result.items()) {
            number++;
            text.append("\n\n").append(number).append(". ").append(OperatorText.summary(item.title(), 70)).append("\n")
                    .append(Objects.requireNonNullElse(item.cityCode(), "全站")).append(" · ")
                    .append(status(item)).append(" · 版本 ").append(item.version())
                    .append(" · ").append(item.id().toString(), 0, 8);
            rows.add(controls(operator, page, item, number));
        }
        if (result.isEmpty()) {
            text.append("\n本页暂无内容。");
        }
        var navigation = new ArrayList<InlineKeyboardButton>();
        if (page.index() > 0) {
            navigation.add(navigate(operator, page, page.index() - 1, "上一页"));
        }
        navigation.add(navigate(operator, page, page.index(), "刷新"));
        if (result.hasNext() && result.query().offset() + result.query().size() <= PageQuery.MAX_OFFSET) {
            navigation.add(navigate(operator, page, page.index() + 1, "下一页"));
        }
        rows.add(navigation);
        return new TelegramText(text.toString(), null, new InlineKeyboardMarkup(rows));
    }

    /** 键盘在正文下方，以行号对应标题。标题和编辑链接不进入回调快照。 */
    private List<InlineKeyboardButton> controls(TelegramOperator operator, ContentPage page,
            ContentItemBrief item, int number) {
        var row = new ArrayList<InlineKeyboardButton>();
        for (ContentAction action : ContentAction.available(page.command(), item)) {
            ObjectNode data = page.payload(page.index()).put("action", action.name()).put("id", item.id().toString());
            if (item.cityCode() != null) {
                data.put("city", item.cityCode());
            }
            var button = new BotCallbackAction(CHANGE, data, item.version(), null);
            row.add(new InlineKeyboardButton(number + " " + action.label(), callbacks.issue(operator, button), null));
        }
        if (!"notices".equals(page.command())) {
            console.link("admin", "content", page.command(), item.id().toString())
                    .ifPresent(url -> row.add(new InlineKeyboardButton(number + " Web 后台", null, url)));
        }
        return row;
    }

    private InlineKeyboardButton navigate(TelegramOperator operator, ContentPage page, int index, String label) {
        var button = new BotCallbackAction(PAGE, page.payload(index), null, null);
        return new InlineKeyboardButton(label, callbacks.issue(operator, button), null);
    }

    private static String status(ContentItemBrief item) {
        if (item.enabled() != null) {
            return item.enabled() ? "已启用" : "已停用";
        }
        String publication = switch (item.publishStatus()) {
            case "PUBLISHED" -> "已发布";
            case "UNPUBLISHED" -> "已下架";
            case null, default -> "草稿";
        };
        if (item.pinned() != null) {
            return publication + (item.pinned() ? " · 已置顶" : " · 未置顶");
        }
        return publication + (Boolean.TRUE.equals(item.featured()) ? " · 已精选" : " · 未精选");
    }
}
