package com.studentunion.telegrambot.handler.auction;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.auction.api.AuctionBrief;
import com.studentunion.auction.api.AuctionDetailSnapshot;
import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.banner.BannerSpec;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.handler.BotConfirmation;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotConversationRepository;
import com.studentunion.telegrambot.state.BotNavigation;

/** 竞拍卡片正文交给统一出口转义。写按钮只携带一次性令牌，场次和已读版本留在服务端。 */
@Component
final class AuctionCards {
    static final String PAGE = BotNavigation.AUCTIONS;
    static final String DETAIL = BotNavigation.AUCTION;
    static final String PREPARE = "auction.prepare";
    static final String CONFIRM = "auction.confirm";

    private static final int PAGE_SIZE = 5;

    private final AuctionOpsPort auctions;
    private final BotCallbackRepository callbacks;
    private final ConsoleLinkBuilder links;
    private final Clock clock;
    private final AuctionDashboard dashboard;

    AuctionCards(AuctionOpsPort auctions, BotCallbackRepository callbacks,
            ConsoleLinkBuilder links, Clock clock, AuctionDashboard dashboard) {
        this.auctions = auctions;
        this.callbacks = callbacks;
        this.links = links;
        this.clock = clock;
        this.dashboard = dashboard;
    }

    BannerSpec banner() {
        return dashboard.banner();
    }

    /** 每页最多五场，翻页按钮保留原筛选条件且不签发超过共享偏移上限的查询。 */
    TelegramText page(TelegramOperator operator, @Nullable String status, int index) {
        PageQuery query = PageQuery.of(index, PAGE_SIZE);
        PageResult<AuctionBrief> page = auctions.listAuctions(status, query);
        StringBuilder text = new StringBuilder("竞拍场次 · %s · 第 %d 页 · 共 %d 场\n".formatted(
                status == null ? "全部" : status, index + 1, page.totalElements()));
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        rows.add(dashboard.tabs(operator, false));
        rows.add(List.of(filter(operator, status, null, "全部"), filter(operator, status, "SCHEDULED", "待上架"),
                filter(operator, status, "ACTIVE", "进行中"), filter(operator, status, "SETTLED", "已交割"),
                filter(operator, status, "CANCELLED", "已取消")));
        int number = 0;
        for (AuctionBrief auction : page.items()) {
            number++;
            text.append("\n%d. %s · 最高价 %s · 出价人数 %s（%d 笔）".formatted(
                    number, auction.status(), price(auction.highestBidAmount()), auction.bidderCount(),
                    auction.bidCount()));
            rows.add(List.of(button(operator, number + ". " + OperatorText.summary(auction.title(), 32),
                    new BotCallbackAction(DETAIL, target(auction.auctionId()), null, null))));
        }
        if (page.isEmpty()) {
            text.append("\n本页暂无场次。");
        }

        List<InlineKeyboardButton> navigation = new ArrayList<>();
        if (index > 0) {
            navigation.add(button(operator, "上一页", pageAction(status, index - 1)));
        }
        navigation.add(button(operator, BotCardPresenter.REFRESH, pageAction(status, index)));
        if (page.hasNext() && query.offset() + PAGE_SIZE <= PageQuery.MAX_OFFSET) {
            navigation.add(button(operator, "下一页", pageAction(status, index + 1)));
        }
        rows.add(navigation);
        return card(text.toString(), rows);
    }

    /** 详情按钮依据同一时刻判断是否可用，管理台基址未配置时省略深链。 */
    TelegramText detail(TelegramOperator operator, UUID auctionId) {
        AuctionDetailSnapshot detail = auctions.auctionDetail(auctionId);
        Instant now = clock.instant();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        for (AuctionOperation operation : AuctionOperation.values()) {
            if (operation.available(detail, now)) {
                ObjectNode payload = target(auctionId).put("operation", operation.name());
                rows.add(List.of(button(operator, operation.label(),
                        new BotCallbackAction(PREPARE, payload, detail.version(), null))));
            }
        }
        rows.add(List.of(
                button(operator, BotCardPresenter.REFRESH,
                        new BotCallbackAction(DETAIL, target(auctionId), null, null)),
                button(operator, "← 返回竞拍场次", pageAction(null, 0))));
        links.link("admin", "auctions", auctionId.toString())
                .ifPresent(url -> rows.add(List.of(new InlineKeyboardButton(BotCardPresenter.CONSOLE, null, url))));
        return card(summary(detail), rows);
    }

    /**
     * 只有重新核对过的场次才能生成执行按钮，退款预估保留持仓总额的完整精度。
     * @throws ConflictException 当前状态或时间不再允许该操作
     */
    TelegramText confirmation(TelegramOperator operator, AuctionDetailSnapshot detail,
            AuctionOperation operation, String reason, BotConversationRepository conversations) {
        if (!operation.available(detail, clock.instant())) {
            throw new ConflictException("场次当前状态或时间不允许该操作");
        }
        ObjectNode payload = target(detail.auctionId()).put("operation", operation.name());
        String text = "请再次确认 · " + operation.label() + "\n" + summary(detail);
        payload.put("reason", reason);
        text += "\n原因已收录。发送 /cancel 可取消。";
        if (operation == AuctionOperation.CANCEL) {
            text += "\n取消后将为 %d 人全额退回 %s 积分。".formatted(detail.heldCount(), detail.heldPointsTotal());
        }
        BotCallbackAction confirm = BotConfirmation.prepare(conversations, operator,
                new BotCallbackAction(CONFIRM, payload, detail.version(), null));
        return card(text, List.of(List.of(button(operator, "确认" + operation.label(), confirm))));
    }

    BotCallbackAction refresh(UUID id) {
        return new BotCallbackAction(DETAIL, target(id), null, null);
    }

    /** 发生冲突时废弃旧授权，刷新按钮不能携带版本、理由和任何写入动作。 */
    TelegramText conflict(TelegramOperator operator, UUID id) {
        BotCallbackAction refresh = refresh(id);
        return card("操作冲突（409），场次状态或版本已变更，请刷新核对后再操作。",
                List.of(List.of(button(operator, BotCardPresenter.REFRESH, refresh))));
    }

    private InlineKeyboardButton filter(TelegramOperator operator, @Nullable String selected, @Nullable String status,
            String label) {
        return button(operator, BotCardPresenter.tab(label, Objects.equals(selected, status)),
                pageAction(status, 0));
    }

    private static BotCallbackAction pageAction(@Nullable String status, int index) {
        ObjectNode payload = JsonNodeFactory.instance.objectNode().put("page", index).put("status", status);
        return new BotCallbackAction(PAGE, payload, null, null);
    }

    private InlineKeyboardButton button(TelegramOperator operator, String label, BotCallbackAction action) {
        return new InlineKeyboardButton(label, callbacks.issue(operator, action), null);
    }

    private static ObjectNode target(UUID auctionId) {
        return JsonNodeFactory.instance.objectNode().put("auctionId", auctionId.toString());
    }

    private static TelegramText card(String text, List<List<InlineKeyboardButton>> rows) {
        return new TelegramText(text, null, rows.isEmpty() ? null : new InlineKeyboardMarkup(rows));
    }

    private static String summary(AuctionDetailSnapshot detail) {
        return """
                %s
                场次 %s
                状态 %s · 版本 %d
                起拍价 %d 积分 · 最高价 %s · 出价 %d 笔
                持仓 %d 人 · 冻结总额 %s 积分
                开始时间 %s UTC
                原定截止 %s UTC
                实际截止 %s UTC""".formatted(
                title(detail.title()), detail.auctionId(), detail.status(), detail.version(),
                detail.startingPrice(), price(detail.highestBidAmount()), detail.bidCount(),
                detail.heldCount(), detail.heldPointsTotal(),
                detail.startsAt(), detail.scheduledEndsAt(), detail.effectiveEndsAt());
    }

    private static String title(String title) {
        return OperatorText.summary(title, 48);
    }

    private static String price(@Nullable Long amount) {
        return amount == null ? "暂无出价" : amount + " 积分";
    }
}
