package com.studentunion.telegrambot.handler.catalog;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.catalog.api.CatalogListingChange;
import com.studentunion.catalog.api.CatalogListingSnapshot;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.handler.common.BotCommandChat;

import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.CITY;
import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.ID;
import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.PUBLISHED;
import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.SEARCH;
import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.VERIFIED;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.ADMIN;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.REVIEWER;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.command;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("车库管理入口与档案检索")
class CatalogCommandHandlerTests {
    private final CatalogCommandFixture fixture = new CatalogCommandFixture();
    private final BotCommandChat chat = fixture.chat;

    @Nested
    @DisplayName("管理员权限")
    class Permissions {
        @Test
        @DisplayName("注册三个命令以及菜单签发的专区回调")
        void exposesCatalogRoutes() {
            assertThat(fixture.handler.commands()).containsExactlyInAnyOrder("listing", "avail", "collections");
            assertThat(fixture.handler.callbackActions()).contains(CatalogMenu.collections().actionType());
        }

        @ParameterizedTest
        @ValueSource(strings = {"listing A01", "avail cd A01 resting", "collections cd"})
        @DisplayName("审核员在读取资源、签发按钮或保存对话之前被拒绝")
        void rejectsReviewer(String line) {
            fixture.handler.handleCommand(command(REVIEWER, line));

            assertThat(chat.last().text()).contains("无权限", "管理员");
            verifyNoInteractions(fixture.catalog, fixture.conversations);
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).containsExactly("← 返回首页");
        }

        @Test
        @DisplayName("管理员降级后不能继续使用旧发布按钮")
        void checksRoleAgain() {
            fixture.open(VERIFIED);

            fixture.handler.handleCallback(chat.click(REVIEWER, "发布"));

            assertThat(chat.last().text()).contains("无权限");
            verify(fixture.catalog, never()).publishListing(any(), anyLong(), any(), any());
        }
    }

    @Nested
    @DisplayName("检索与详情")
    class Search {
        @ParameterizedTest
        @ValueSource(strings = {"listing", "collections cd cq", "collections _"})
        @DisplayName("无关键词或城市条件非法时提示用法")
        void invalidInput(String line) {
            fixture.handler.handleCommand(command(ADMIN, line));

            assertThat(chat.last().text()).contains("用法");
            verifyNoInteractions(fixture.catalog);
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).containsExactly("← 返回首页");
        }

        @Test
        @DisplayName("未匹配时不签发任何操作令牌")
        void noMatch() {
            when(fixture.catalog.searchListings(null, "无匹配", SEARCH))
                    .thenReturn(new PageResult<>(List.of(), SEARCH, 0));

            fixture.handler.handleCommand(command(ADMIN, "listing 无匹配"));

            assertThat(chat.last().text()).contains("未找到");
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).doesNotContain("发布", "下架");
        }

        @Test
        @DisplayName("多词模糊检索只列前五项，按钮按所选稳定标识和所属城市打开详情")
        void opensSelectedResult() {
            List<CatalogListingBrief> rows = IntStream.rangeClosed(1, 5)
                    .mapToObj(i -> new CatalogListingBrief(UUID.randomUUID(), "cd", "A0" + i, "花名" + i,
                            AvailabilityStatus.OPEN, "DRAFT", "PENDING", 1))
                    .toList();
            UUID selected = rows.get(3).id();
            when(fixture.catalog.searchListings(null, "花名 关键词", SEARCH))
                    .thenReturn(new PageResult<>(rows, SEARCH, 25));
            when(fixture.catalog.listingDetail(selected, CITY)).thenReturn(new CatalogListingSnapshot(
                    selected, "cd", "A04", "花名4", AvailabilityStatus.OPEN, "DRAFT", "PENDING", 0, null, 2));

            fixture.handler.handleCommand(command(ADMIN, "listing 花名 关键词"));

            assertThat(chat.last().text()).contains("25 条", "前 5 条");
            assertThat(chat.buttons()).filteredOn(button -> button.text().contains("花名")).hasSize(5)
                    .allSatisfy(button -> {
                        assertThat(button.text()).contains("cd / A0");
                        assertThat(button.callbackData()).matches("cb:[0-9]+");
                    });
            assertThat(chat.action("cd / A04 · 花名4").expectedVersion()).isNull();
            fixture.click("cd / A04 · 花名4");
            assertThat(chat.last().text()).contains("A04", "花名4", "版本号：2");
            verify(fixture.catalog).listingDetail(selected, CITY);
        }

        @Test
        @DisplayName("唯一命中展示新快照并为三个营业按钮与下架绑定同一版本")
        void directDetail() {
            fixture.open(PUBLISHED);

            assertThat(chat.last().text()).contains("编号：<code>A01</code>", "花名：小雨", "城市：cd", "营业状态：OPEN",
                    "发布状态：PUBLISHED", "核验状态：VERIFIED", "版本号：7");
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).doesNotContain("发布");
            for (String label : List.of("🟢 营业", "🟡 休息", "⚪ 未知", "下架")) {
                assertThat(chat.action(label).expectedVersion()).isEqualTo(7L);
                assertThat(fixture.handler.callbackActions()).contains(chat.action(label).actionType());
            }
            assertThat(chat.button("🌐 打开管理台").url()).isEqualTo("https://console.example.org/admin/listings/" + ID);
        }

        @ParameterizedTest
        @CsvSource({"DRAFT,PENDING", "UNPUBLISHED,REVOKED"})
        @DisplayName("未核验或核验已撤销时不提供发布按钮，未配置管理台时省略链接")
        void unpublishedWithoutVerification(String status, String compliance) {
            var withoutLinks = new CatalogCommandFixture("");
            withoutLinks.open(new CatalogListingSnapshot(ID, "cd", "A01", "小雨", AvailabilityStatus.OPEN,
                    status, compliance, 0, null, 2));

            assertThat(withoutLinks.chat.buttons()).extracting(InlineKeyboardButton::text)
                    .containsExactly("🟢 营业", "🟡 休息", "⚪ 未知", "↻ 刷新", "← 返回档案管理", "← 返回首页");
        }
    }

    @Nested
    @DisplayName("档案发布")
    class Publication {
        @Test
        @DisplayName("已核验未发布的档案按卡片版本发布")
        void publishes() {
            fixture.open(VERIFIED);
            when(fixture.catalog.publishListing(ID, 7, CITY, ADMIN.actor()))
                    .thenReturn(new CatalogListingChange(ID, 8, "PUBLISHED", "VERIFIED"));

            fixture.click("发布");

            verify(fixture.catalog).publishListing(ID, 7, CITY, ADMIN.actor());
            assertThat(chat.last().text()).contains("已发布", "版本号：8");
        }

        @Test
        @DisplayName("发布冲突只提供刷新按钮，刷新后以最新版本重建可用动作")
        void refreshesPublication() {
            fixture.open(VERIFIED);
            when(fixture.catalog.publishListing(ID, 7, CITY, ADMIN.actor())).thenThrow(new ConflictException("版本失效"));
            when(fixture.catalog.listingDetail(ID, CITY)).thenReturn(new CatalogListingSnapshot(
                    ID, "cd", "A02", "新花名", AvailabilityStatus.OPEN, "PUBLISHED", "VERIFIED", 0, null, 9));

            fixture.click("发布");

            assertThat(chat.last().text()).contains("409", "已被他人修改");
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).containsExactly("↻ 刷新", "← 返回首页");
            fixture.click("↻ 刷新");
            assertThat(chat.last().text()).contains("A02", "新花名");
            assertThat(chat.action("下架").expectedVersion()).isEqualTo(9);
            verify(fixture.catalog).publishListing(ID, 7, CITY, ADMIN.actor());
        }
    }
}
