package com.studentunion.telegrambot.handler.content;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.content.api.ContentItemBrief;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;

/**
 * 翻页和状态写入后需要恢复的列表范围。全站列表中的单条稿件仍然可以归属特定城市。
 *
 * @param command 列表对应的私聊命令，决定查询的内容类型及后台链接
 * @param city 筛选城市，空表示所有城市和全站稿件
 * @param index 从零开始的页码
 */
record ContentPage(String command, @Nullable CityCode city, int index) {
    private static final int PAGE_SIZE = 5;

    static ContentPage first(String command, String arguments) {
        if (!arguments.isEmpty() && !arguments.matches(CityCode.REGEX)) {
            throw new BusinessException("请提供有效的城市代码，省略城市时查询全部范围");
        }
        return new ContentPage(command, arguments.isEmpty() ? null : new CityCode(arguments), 0);
    }

    static ContentPage restore(JsonNode data) {
        CityCode city = data.hasNonNull("filter") ? new CityCode(data.required("filter").asString()) : null;
        return new ContentPage(data.path("command").stringValue("notices"), city, data.path("page").intValue(0));
    }

    PageResult<ContentItemBrief> load(ContentOpsPort content) {
        PageQuery query = PageQuery.of(index, PAGE_SIZE);
        return switch (command) {
            case "notices" -> content.listNotices(city, query);
            case "announcements" -> content.listAnnouncements(city, query);
            case "entertainments" -> content.listEntertainments(city, query);
            default -> throw new BusinessException("内容列表已失效，请重新查询");
        };
    }

    ObjectNode payload(int page) {
        ObjectNode data = JsonNodeFactory.instance.objectNode().put("command", command).put("page", page);
        if (city != null) {
            data.put("filter", city.value());
        }
        return data;
    }

    String heading() {
        String title = switch (command) {
            case "notices" -> "通知条";
            case "announcements" -> "公告";
            case "entertainments" -> "娱乐文章";
            default -> throw new BusinessException("未知的内容类型");
        };
        return title + " · " + (city == null ? "全部范围" : city.value()) + " · 第 " + (index + 1) + " 页";
    }
}
