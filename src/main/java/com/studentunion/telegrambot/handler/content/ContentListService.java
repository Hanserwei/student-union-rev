package com.studentunion.telegrambot.handler.content;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.content.api.ContentChangeSnapshot;
import com.studentunion.content.api.ContentItemBrief;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.content.api.ContentStatsSnapshot;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.telegrambot.banner.BannerMetric;
import com.studentunion.telegrambot.banner.BannerSpec;
import com.studentunion.telegrambot.banner.BannerTone;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotNavigation;

/** 管理员内容列表。一次写入可能改变排序，成功后按原筛选范围重查，冲突后通过只读导航刷新。 */
@Component
final class ContentListService {
    static final String PAGE = BotNavigation.CONTENT;
    static final String CHANGE = "content.change";

    private final ContentOpsPort content;
    private final BotCardPresenter presenter;
    private final ConsoleLinkBuilder console;

    ContentListService(ContentOpsPort content, BotCardPresenter presenter, ConsoleLinkBuilder console) {
        this.content = content;
        this.presenter = presenter;
        this.console = console;
    }

    /** 只提交签发时的目标状态和版本。冲突向外传播，避免在回滚事务中重签按钮。 */
    TelegramText change(TelegramOperator operator, ContentPage page, BotCallbackAction button) {
        ContentAction action = ContentAction.valueOf(button.payload().required("action").asString());
        ContentChangeSnapshot result = action.apply(content, button);
        String notice = action.label() + "成功，版本 " + result.version() + "。\n";
        return show(operator, page, notice);
    }

    BannerSpec banner(ContentPage page) {
        ContentStatsSnapshot stats = content.stats(page.city());
        return new BannerSpec("内容运营", page.city() == null ? "全站" : page.city().value(),
                "管理员 · 内容发布与展示", BannerTone.INDIGO, List.of(
                        new BannerMetric("生效通知", stats.activeNotices(), BannerTone.GOOD),
                        new BannerMetric("已发布公告", stats.publishedAnnouncements(), BannerTone.INFO),
                        new BannerMetric("娱乐文章", stats.publishedEntertainments(), BannerTone.INFO),
                        new BannerMetric("FAQ", stats.publishedFaqs(), BannerTone.INFO)));
    }

    /** 每条标题与按钮靠页内序号对应，标识前缀便于区分重名或已隐去标题的稿件。 */
    TelegramText show(TelegramOperator operator, ContentPage page, String notice) {
        PageResult<ContentItemBrief> result = page.load(content);
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        rows.add(List.of(tab(operator, page, "notices", "通知条"), tab(operator, page, "announcements", "公告"),
                tab(operator, page, "entertainments", "娱乐文章")));
        var text = new StringBuilder(notice).append(page.heading()).append(" · 共 ").append(result.totalElements())
                .append(" 条");
        int number = 0;
        for (ContentItemBrief item : result.items()) {
            number++;
            text.append("\n").append(number).append(". ").append(OperatorText.summary(item.title(), 18)).append(" · ")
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
        navigation.add(navigate(operator, page, page.index(), BotCardPresenter.REFRESH));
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
            row.add(presenter.button(operator, number + " " + action.label(), button));
        }
        if (!"notices".equals(page.command())) {
            console.link("admin", "content", page.command(), item.id().toString())
                    .ifPresent(url -> row.add(new InlineKeyboardButton(BotCardPresenter.CONSOLE, null, url)));
        }
        return row;
    }

    private InlineKeyboardButton tab(TelegramOperator operator, ContentPage page, String command, String label) {
        ContentPage target = new ContentPage(command, page.city(), 0);
        return navigate(operator, target, 0, BotCardPresenter.tab(label, page.command().equals(command)));
    }

    private InlineKeyboardButton navigate(TelegramOperator operator, ContentPage page, int index, String label) {
        var button = new BotCallbackAction(PAGE, page.payload(index).put("paging", index != page.index()), null, null);
        return presenter.button(operator, label, button);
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
