package com.studentunion.telegrambot.handler.catalog;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import com.studentunion.catalog.api.CatalogCollectionBrief;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotTextFormatter;

/** 专区上下架与档案下架使用不同流程。专区操作不需要原因，按当前按钮确认的目标状态提交。 */
@Component
final class CollectionCommandService {
    private final CatalogOpsPort catalog;
    private final CatalogReplies replies;

    CollectionCommandService(CatalogOpsPort catalog, CatalogReplies replies) {
        this.catalog = catalog;
        this.replies = replies;
    }

    TelegramText firstPage(TelegramOperator operator, String arguments) {
        if (!arguments.isEmpty() && !arguments.matches(CityCode.REGEX)) {
            return CatalogReplies.text("用法：" + CatalogMenu.COLLECTIONS_USAGE);
        }
        CityCode filter = arguments.isEmpty() ? null : new CityCode(arguments);
        return list(operator, new CollectionPage(filter, 0));
    }

    /** 普通翻页保留筛选条件。冲突后的刷新还要按稳定标识定位原专区，不能沿用原行号。 */
    TelegramText page(TelegramOperator operator, JsonNode payload) {
        CollectionPage page = CollectionPage.from(payload);
        if (!payload.hasNonNull("collectionId")) {
            return list(operator, page);
        }
        UUID id = UUID.fromString(payload.required("collectionId").asString());
        var city = new CityCode(payload.required("cityCode").asString());
        return refresh(operator, page, id, city);
    }

    /** 使用原按钮声明的发布意图和版本，避免冲突时按最新状态反向操作。 */
    TelegramText toggle(TelegramOperator operator, JsonNode payload, long version) {
        CollectionPage page = CollectionPage.from(payload);
        UUID id = UUID.fromString(payload.required("collectionId").asString());
        var city = new CityCode(payload.required("cityCode").asString());
        boolean publish = payload.required("publish").booleanValue();
        CatalogCollectionBrief updated;
        try {
            updated = catalog.setCollectionPublished(id, version, publish, city.value(), operator.actor());
        } catch (ConflictException | OptimisticLockingFailureException stale) {
            return replies.conflict(operator, page.refresh(id, city));
        }
        return detail(operator, page, updated, publish ? "专区已发布" : "专区已下架");
    }

    private TelegramText list(TelegramOperator operator, CollectionPage page) {
        PageResult<CatalogCollectionBrief> result = catalog.listCollections(page.filter(), page.query());
        String scope = page.filter() == null ? "全站" : page.filter().value();
        if (result.isEmpty()) {
            return page.number() == 0
                    ? CatalogReplies.text(scope + " 暂无专区。")
                    : CatalogReplies.withButton("该页已无专区，请返回首页。", replies.button(operator, "首页", page.goTo(0)));
        }

        var rows = new ArrayList<List<InlineKeyboardButton>>();
        var text = new StringBuilder("%s 专区 · 第 %d/%d 页".formatted(scope, page.number() + 1, result.totalPages()));
        for (CatalogCollectionBrief item : result.items()) {
            int index = rows.size() + 1;
            text.append("\n%d. %s / %s · %s（版本 %d）".formatted(index, item.cityCode(),
                    BotTextFormatter.truncate(item.title(), 100), item.publishStatus(), item.version()));
            rows.add(List.of(toggleButton(operator, page, item, index + ". ")));
        }
        var navigation = new ArrayList<InlineKeyboardButton>();
        if (page.number() > 0) {
            navigation.add(replies.button(operator, "上一页", page.goTo(page.number() - 1)));
        }
        if (result.hasNext() && result.query().offset() + CollectionPage.SIZE <= PageQuery.MAX_OFFSET) {
            navigation.add(replies.button(operator, "下一页", page.goTo(page.number() + 1)));
        }
        if (!navigation.isEmpty()) {
            rows.add(navigation);
        }
        return CatalogReplies.withButtons(text.toString(), rows);
    }

    /** 运营端口只公开列表读模型。通常原页即可命中，遇到重排则在该城市内按大页有界查找。 */
    private TelegramText refresh(TelegramOperator operator, CollectionPage page, UUID id, CityCode city) {
        PageResult<CatalogCollectionBrief> result = catalog.listCollections(page.filter(), page.query());
        Predicate<CatalogCollectionBrief> matches = item -> id.equals(item.id())
                && city.value().equals(item.cityCode());
        Optional<CatalogCollectionBrief> target = result.items().stream().filter(matches).findFirst();
        if (target.isEmpty() && (page.number() > 0 || result.hasNext())) {
            target = CatalogPageSearch.find(query -> catalog.listCollections(city, query), matches);
        }
        return target.map(item -> detail(operator, page, item, "专区详情"))
                .orElseGet(() -> CatalogReplies.withButton("未在当前范围内找到该专区，请重新查看列表。",
                        replies.button(operator, "返回列表", page.open())));
    }

    private TelegramText detail(TelegramOperator operator, CollectionPage page, CatalogCollectionBrief item,
            String heading) {
        String text = String.join("\n", heading, "标题：" + BotTextFormatter.truncate(item.title(), 256),
                "城市：" + item.cityCode(), "路径：" + BotTextFormatter.truncate(item.slug(), 256),
                "发布状态：" + item.publishStatus(), "版本号：" + item.version());
        return CatalogReplies.withButtons(text, List.of(List.of(toggleButton(operator, page, item, ""),
                replies.button(operator, "返回列表", page.open()))));
    }

    private InlineKeyboardButton toggleButton(TelegramOperator operator, CollectionPage page,
            CatalogCollectionBrief item, String prefix) {
        boolean publish = !"PUBLISHED".equals(item.publishStatus());
        String label = prefix + (publish ? "发布 " : "下架 ") + BotTextFormatter.truncate(item.title(), 18);
        return replies.button(operator, label, page.toggle(item, publish));
    }
}
