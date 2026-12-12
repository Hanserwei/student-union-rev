package com.studentunion.telegrambot.handler.catalog;

import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.catalog.api.CatalogListingSnapshot;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.telegrambot.handler.OperatorText;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotNavigation;

/**
 * 从检索、详情到下架对话沿用同一目标，改号后也不按旧编号重新匹配档案。
 *
 * @param id 用于读写的稳定档案标识
 * @param city 业务端口须同时核对的档案所属城市
 * @param displayCode 操作者选中时看到的编号，仅用于确认提示
 */
record ListingTarget(UUID id, CityCode city, String displayCode) {
    static final String DETAIL = BotNavigation.LISTING;

    static ListingTarget of(CatalogListingBrief row) {
        return new ListingTarget(row.id(), new CityCode(row.cityCode()), row.displayCode());
    }

    static ListingTarget of(CatalogListingSnapshot listing) {
        return new ListingTarget(listing.id(), new CityCode(listing.cityCode()), listing.displayCode());
    }

    static ListingTarget from(JsonNode payload) {
        return new ListingTarget(UUID.fromString(payload.required("listingId").asString()),
                new CityCode(payload.required("cityCode").asString()), payload.required("displayCode").asString());
    }

    /** 每个动作持有独立副本，营业状态和下架步骤的版本不能串入其他按钮。 */
    ObjectNode payload() {
        return JsonNodeFactory.instance.objectNode()
                .put("listingId", id.toString())
                .put("cityCode", city.value())
                .put("displayCode", displayCode);
    }

    BotCallbackAction detail() {
        return new BotCallbackAction(DETAIL, payload(), null, null);
    }

    String label() {
        return city.value() + " / " + OperatorText.summary(displayCode, 256);
    }
}
