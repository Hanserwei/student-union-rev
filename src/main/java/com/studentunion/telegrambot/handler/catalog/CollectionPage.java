package com.studentunion.telegrambot.handler.catalog;

import java.util.UUID;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.catalog.api.CatalogCollectionBrief;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotNavigation;

/**
 * 专区列表的浏览位置。全站列表内也要把每个按钮绑定到专区的实际城市。
 *
 * @param filter 选择的城市范围，空值表示全站
 * @param number 从零开始的页码，按钮只在允许的偏移范围内签发
 */
record CollectionPage(@Nullable CityCode filter, int number) {
    static final String PAGE = BotNavigation.COLLECTIONS;
    static final String TOGGLE = "catalog.collections.toggle";
    static final int SIZE = 5;

    static CollectionPage from(JsonNode payload) {
        CityCode city = payload.hasNonNull("filterCity")
                ? new CityCode(payload.required("filterCity").asString())
                : null;
        return new CollectionPage(city, payload.required("page").intValue());
    }

    PageQuery query() {
        return PageQuery.of(number, SIZE);
    }

    BotCallbackAction open() {
        return new BotCallbackAction(PAGE, payload(), null, null);
    }

    /** 刷新只携带定位信息，不能复用冲突前的目标状态或版本。 */
    BotCallbackAction refresh(UUID id, CityCode city) {
        return new BotCallbackAction(PAGE, target(id, city), null, null);
    }

    BotCallbackAction toggle(CatalogCollectionBrief item, boolean publish) {
        ObjectNode data = target(item.id(), new CityCode(item.cityCode())).put("publish", publish);
        return new BotCallbackAction(TOGGLE, data, item.version(), null);
    }

    BotCallbackAction goTo(int page) {
        return new CollectionPage(filter, page).open();
    }

    private ObjectNode target(UUID id, CityCode city) {
        return payload().put("collectionId", id.toString()).put("cityCode", city.value());
    }

    private ObjectNode payload() {
        ObjectNode data = JsonNodeFactory.instance.objectNode().put("page", number);
        if (filter != null) {
            data.put("filterCity", filter.value());
        }
        return data;
    }
}
