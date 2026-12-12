package com.studentunion.telegrambot.handler.catalog;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.catalog.api.CatalogListingChange;
import com.studentunion.catalog.api.CatalogListingSnapshot;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotTextFormatter;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotCommitActions;

/** 档案选择与状态变更。模糊搜索只供浏览，写入须锁定所属城市、稳定标识与操作者看到的版本。 */
@Component
final class ListingCommandService {
    static final String AVAILABILITY = "catalog.listing.availability";
    static final String PUBLISH = "catalog.listing.publish";
    static final String UNPUBLISH = "catalog.listing.unpublish";
    static final String CONFIRM_UNPUBLISH = "catalog.listing.confirm_unpublish";
    private static final int SEARCH_LIMIT = 5;

    private final CatalogOpsPort catalog;
    private final CatalogReplies replies;
    private final ConsoleLinkBuilder links;

    ListingCommandService(CatalogOpsPort catalog, CatalogReplies replies, ConsoleLinkBuilder links) {
        this.catalog = catalog;
        this.replies = replies;
        this.links = links;
    }

    /** 仅总匹配数为一时直达详情，避免把截断列表的首项误认为唯一结果。 */
    TelegramText search(TelegramOperator operator, String query) {
        if (query.isBlank()) {
            return CatalogReplies.text("用法：" + CatalogMenu.LISTING_USAGE);
        }
        PageResult<CatalogListingBrief> matches = catalog.searchListings(null, query, PageQuery.of(0, SEARCH_LIMIT));
        if (matches.isEmpty()) {
            return CatalogReplies.text("未找到匹配档案，请核对编号或关键词。");
        }
        if (matches.totalElements() == 1) {
            return detail(operator, ListingTarget.of(matches.items().getFirst()));
        }

        var rows = new ArrayList<List<InlineKeyboardButton>>();
        var message = new StringBuilder("匹配档案 " + matches.totalElements() + " 条");
        if (matches.hasNext()) {
            message.append("，仅显示前 ").append(SEARCH_LIMIT).append(" 条，请缩小检索范围。");
        }
        for (CatalogListingBrief item : matches.items()) {
            int index = rows.size() + 1;
            ListingTarget target = ListingTarget.of(item);
            message.append("\n%d. %s · %s".formatted(index, BotTextFormatter.truncate(target.label(), 100),
                    OperatorText.summary(item.stageName(), 100)));
            rows.add(List.of(replies.button(operator, "查看详情 " + index, target.detail())));
        }
        return CatalogReplies.withButtons(message.toString(), rows);
    }

    /** 每次打开或刷新均重新获取详情，所有写按钮基于同一份快照签发。 */
    TelegramText detail(TelegramOperator operator, ListingTarget target) {
        CatalogListingSnapshot listing = catalog.listingDetail(target.id(), target.city());
        String card = String.join("\n",
                "编号：" + OperatorText.summary(listing.displayCode(), 256),
                "花名：" + OperatorText.summary(listing.stageName(), 256),
                "城市：" + listing.cityCode(),
                "营业状态：" + listing.availabilityStatus(),
                "发布状态：" + listing.publishStatus(),
                "核验状态：" + listing.complianceStatus(),
                "版本号：" + listing.version());
        return CatalogReplies.withButtons(card, controls(operator, listing));
    }

    /** 快捷指令只接受端口支持的营业状态，编号保留原始大小写。 */
    TelegramText availability(TelegramOperator operator, String arguments) {
        String[] parts = arguments.split("\\s+");
        if (parts.length != 3 || !parts[0].matches(CityCode.REGEX)) {
            return CatalogReplies.text("用法：" + CatalogMenu.AVAIL_USAGE);
        }
        AvailabilityStatus status;
        try {
            status = AvailabilityStatus.valueOf(parts[2].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            return CatalogReplies.text("用法：" + CatalogMenu.AVAIL_USAGE);
        }
        return changeByCode(operator, new CityCode(parts[0]), parts[1], status);
    }

    TelegramText changeAvailability(TelegramOperator operator, ListingTarget target, long version,
            AvailabilityStatus status) {
        return update(operator, target, "营业状态已更新为 " + status,
                () -> catalog.changeAvailability(target.id(), version, status, target.city(), operator.actor()));
    }

    TelegramText publish(TelegramOperator operator, ListingTarget target, long version) {
        return update(operator, target, "档案已发布",
                () -> catalog.publishListing(target.id(), version, target.city(), operator.actor()));
    }

    /** 确认卡固定最初查阅的城市、档案和版本，不能在收到理由后重读版本覆盖并发修改。 */
    TelegramText confirmUnpublish(TelegramOperator operator, ListingTarget target, long version, String reason) {
        var action = new BotCallbackAction(CONFIRM_UNPUBLISH, target.payload().put("reason", reason), version, null);
        String summary = "确认下架档案 " + target.label() + "（版本 " + version + "）\n原因 " + reason;
        return CatalogReplies.withButton(summary, replies.button(operator, "确认下架", action));
    }

    TelegramText unpublish(TelegramOperator operator, ListingTarget target, long version, String reason) {
        return update(operator, target, "档案已下架",
                () -> catalog.unpublishListing(target.id(), version, reason, target.city(), operator.actor()));
    }

    /** 端口按修改时间返回模糊命中，精确编号可能不在首页。仅同城当前编号唯一，不能按花名或前缀写入。 */
    private TelegramText changeByCode(TelegramOperator operator, CityCode city, String displayCode,
            AvailabilityStatus status) {
        Optional<CatalogListingBrief> target = CatalogPageSearch.find(
                page -> catalog.searchListings(city, displayCode, page),
                item -> city.value().equals(item.cityCode()) && displayCode.equals(item.displayCode()));
        if (target.isEmpty()) {
            return CatalogReplies.text("该城市未找到完全匹配的档案编号，请核对城市及编号大小写。");
        }
        CatalogListingBrief item = target.orElseThrow();
        return changeAvailability(operator, ListingTarget.of(item), item.version(), status);
    }

    /** 同时处理业务版本预检与仓储提交时的并发冲突，成功回执沿用端口返回的新版本。 */
    private TelegramText update(TelegramOperator operator, ListingTarget target, String outcome,
            Supplier<CatalogListingChange> write) {
        CatalogListingChange result;
        try {
            result = write.get();
        } catch (ConflictException | OptimisticLockingFailureException stale) {
            return replies.conflict(operator, target.detail());
        }
        BotCommitActions.recordWrite(target.id(), result.version());
        String receipt = "%s · %s（版本号：%d）".formatted(target.label(), outcome, result.version());
        return CatalogReplies.withButton(receipt, replies.button(operator, "刷新详情", target.detail()));
    }

    /** 合规结论只能在 Web 工作台作出。按钮按当前资格显示，真正发布时由业务端口再次校验。 */
    private List<List<InlineKeyboardButton>> controls(TelegramOperator operator, CatalogListingSnapshot listing) {
        ListingTarget target = ListingTarget.of(listing);
        var rows = new ArrayList<List<InlineKeyboardButton>>();
        var statuses = new ArrayList<InlineKeyboardButton>();
        for (AvailabilityStatus status : AvailabilityStatus.values()) {
            var action = new BotCallbackAction(AVAILABILITY, target.payload().put("availabilityStatus", status.name()),
                    listing.version(), null);
            statuses.add(replies.button(operator, status.name(), action));
        }
        rows.add(statuses);
        if ("PUBLISHED".equals(listing.publishStatus())) {
            rows.add(List.of(replies.button(operator, "下架",
                    new BotCallbackAction(UNPUBLISH, target.payload(), listing.version(), null))));
        } else if ("VERIFIED".equals(listing.complianceStatus())) {
            rows.add(List.of(replies.button(operator, "发布",
                    new BotCallbackAction(PUBLISH, target.payload(), listing.version(), null))));
        }
        links.link("admin", "listings", listing.id().toString())
                .ifPresent(url -> rows.add(List.of(new InlineKeyboardButton("在管理台编辑", null, url))));
        return rows;
    }
}
