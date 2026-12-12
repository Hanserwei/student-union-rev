package com.studentunion.telegrambot.handler.catalog;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.studentunion.catalog.api.CatalogCollectionBrief;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.handler.common.BotCommandChat;

import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.CITY;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.ADMIN;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.REVIEWER;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.command;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("专区分页与发布状态")
class CatalogCommandCollectionTests {
    private static final UUID ID = UUID.randomUUID();
    private static final CatalogCollectionBrief DRAFT = new CatalogCollectionBrief(ID, "cd", "recent", "近期", "DRAFT",
            4);
    private static final CatalogCollectionBrief LIVE = new CatalogCollectionBrief(ID, "cd", "recent", "近期",
            "PUBLISHED", 5);
    private static final CatalogCollectionBrief OTHER = new CatalogCollectionBrief(UUID.randomUUID(), "cd", "other",
            "其他", "PUBLISHED", 9);
    private static final PageQuery FIRST = PageQuery.of(0, 5);
    private static final PageQuery SECOND = PageQuery.of(1, 5);

    private final CatalogCommandFixture fixture = new CatalogCommandFixture();
    private final BotCommandChat chat = fixture.chat;

    @Test
    @DisplayName("空列表不签发无目标的上下架按钮")
    void emptyPage() {
        when(fixture.catalog.listCollections(CITY, FIRST)).thenReturn(new PageResult<>(List.of(), FIRST, 0));

        fixture.handler.handleCommand(command(ADMIN, "collections cd"));

        assertThat(chat.last().text()).contains("cd", "暂无专区");
        assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).containsExactly("档案管理", "● 专区管理", "↻ 刷新",
                "← 返回首页");
    }

    @Test
    @DisplayName("前后翻页保留原城市，页面首尾只提供存在的方向")
    void pagesWithinCity() {
        when(fixture.catalog.listCollections(CITY, FIRST)).thenReturn(new PageResult<>(List.of(DRAFT), FIRST, 6));
        when(fixture.catalog.listCollections(CITY, SECOND)).thenReturn(new PageResult<>(List.of(OTHER), SECOND, 6));

        fixture.handler.handleCommand(command(ADMIN, "collections cd"));

        assertThat(chat.last().text()).contains("第 1/2 页", "近期");
        assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).contains("下一页").doesNotContain("上一页");
        fixture.click("下一页");
        assertThat(chat.last().text()).contains("第 2/2 页", "其他");
        assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).contains("上一页").doesNotContain("下一页");
        fixture.click("上一页");
        assertThat(chat.last().text()).contains("第 1/2 页", "近期");
    }

    @ParameterizedTest
    @CsvSource({"true,发布,下架", "false,下架,发布"})
    @DisplayName("全站列表按钮仍绑定具体城市和版本，回执按新状态签发反向操作")
    void changesPublication(boolean publish, String operation, String reverse) {
        CatalogCollectionBrief before = publish ? DRAFT : LIVE;
        CatalogCollectionBrief after = publish
                ? LIVE
                : new CatalogCollectionBrief(ID, "cd", "recent", "近期", "UNPUBLISHED", 6);
        when(fixture.catalog.listCollections(null, FIRST)).thenReturn(new PageResult<>(List.of(before), FIRST, 1));
        when(fixture.catalog.setCollectionPublished(ID, before.version(), publish, "cd", ADMIN.actor()))
                .thenReturn(after);
        fixture.handler.handleCommand(command(ADMIN, "collections"));

        String label = "1. " + operation + " 近期";
        assertThat(chat.action(label).expectedVersion()).isEqualTo(before.version());
        fixture.click(label);

        verify(fixture.catalog).setCollectionPublished(ID, before.version(), publish, "cd", ADMIN.actor());
        assertThat(chat.last().text()).contains("专区已" + operation, after.publishStatus(), "版本号：" + after.version());
        assertThat(chat.action(reverse + " 近期").expectedVersion()).isEqualTo(after.version());
        assertThat(chat.action("返回列表")).isEqualTo(CatalogMenu.collections());
    }

    @Test
    @DisplayName("降级后拒绝旧专区按钮，连发布端口也不可调用")
    void refusesReviewerClick() {
        when(fixture.catalog.listCollections(null, FIRST)).thenReturn(new PageResult<>(List.of(DRAFT), FIRST, 1));
        fixture.handler.handleCommand(command(ADMIN, "collections"));

        fixture.handler.handleCallback(chat.click(REVIEWER, "1. 发布 近期"));

        assertThat(chat.last().text()).contains("无权限");
        verify(fixture.catalog, never()).setCollectionPublished(any(), anyLong(), anyBoolean(), any(), any());
    }

    @Test
    @DisplayName("专区冲突后按原筛选刷新，重排时按原标识在所属城市找回详情")
    void refreshesMovedCollection() {
        when(fixture.catalog.listCollections(null, FIRST))
                .thenReturn(new PageResult<>(List.of(DRAFT), FIRST, 6))
                .thenReturn(new PageResult<>(List.of(OTHER), FIRST, 6));
        PageQuery largePage = PageQuery.of(0, PageQuery.MAX_SIZE);
        when(fixture.catalog.listCollections(CITY, largePage))
                .thenReturn(new PageResult<>(List.of(OTHER, LIVE), largePage, 2));
        when(fixture.catalog.setCollectionPublished(ID, 4, true, "cd", ADMIN.actor()))
                .thenThrow(new ConflictException("已修改"));
        fixture.handler.handleCommand(command(ADMIN, "collections"));

        fixture.click("1. 发布 近期");

        assertThat(chat.last().text()).contains("409", "已被他人修改");
        assertThat(chat.action("↻ 刷新").expectedVersion()).isNull();
        fixture.click("↻ 刷新");
        assertThat(chat.last().text()).contains("近期", "PUBLISHED", "版本号：5").doesNotContain("其他");
        assertThat(chat.action("下架 近期").expectedVersion()).isEqualTo(5);
        verify(fixture.catalog).setCollectionPublished(ID, 4, true, "cd", ADMIN.actor());
    }
}
