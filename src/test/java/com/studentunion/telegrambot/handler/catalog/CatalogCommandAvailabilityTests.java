package com.studentunion.telegrambot.handler.catalog;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.OptimisticLockingFailureException;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.catalog.api.CatalogListingChange;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.handler.common.BotCommandChat;

import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.CITY;
import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.ID;
import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.MATCH;
import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.PUBLISHED;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.ADMIN;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.command;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("档案营业状态")
class CatalogCommandAvailabilityTests {
    private static final PageQuery FIRST = PageQuery.of(0, PageQuery.MAX_SIZE);
    private static final CatalogListingBrief SIMILAR = new CatalogListingBrief(UUID.randomUUID(), "cd", "a01",
            "A01", AvailabilityStatus.UNKNOWN, "PUBLISHED", "VERIFIED", 22);

    private final CatalogCommandFixture fixture = new CatalogCommandFixture();
    private final BotCommandChat chat = fixture.chat;

    @ParameterizedTest
    @EnumSource(AvailabilityStatus.class)
    @DisplayName("详情中每个营业按钮都使用自身状态和签发时的版本")
    void changesFromButton(AvailabilityStatus status) {
        fixture.open(PUBLISHED);
        when(fixture.catalog.changeAvailability(ID, 7, status, CITY, ADMIN.actor()))
                .thenReturn(new CatalogListingChange(ID, 8, "PUBLISHED", "VERIFIED"));

        fixture.click(switch (status) {
            case OPEN -> "🟢 营业";
            case RESTING -> "🟡 休息";
            case UNKNOWN -> "⚪ 未知";
        });

        verify(fixture.catalog).changeAvailability(ID, 7, status, CITY, ADMIN.actor());
        assertThat(chat.last().text()).contains(status.name(), "版本号：8");
    }

    @ParameterizedTest
    @EnumSource(AvailabilityStatus.class)
    @DisplayName("快捷指令从同城模糊命中中选出大小写完全一致的当前编号")
    void changesExactCode(AvailabilityStatus status) {
        when(fixture.catalog.searchListings(CITY, "A01", FIRST))
                .thenReturn(new PageResult<>(List.of(SIMILAR, MATCH), FIRST, 2));
        when(fixture.catalog.changeAvailability(ID, 6, status, CITY, ADMIN.actor()))
                .thenReturn(new CatalogListingChange(ID, 7, "DRAFT", "PENDING"));

        fixture.handler.handleCommand(command(ADMIN, "avail cd A01 " + status.name().toLowerCase(Locale.ROOT)));

        verify(fixture.catalog).changeAvailability(ID, 6, status, CITY, ADMIN.actor());
        assertThat(chat.last().text()).contains("A01", status.name(), "版本号：7");
    }

    @Test
    @DisplayName("即便仅有一条模糊匹配也不改写相似编号")
    void refusesFuzzyWrite() {
        when(fixture.catalog.searchListings(CITY, "A01", FIRST))
                .thenReturn(new PageResult<>(List.of(SIMILAR), FIRST, 1));

        fixture.handler.handleCommand(command(ADMIN, "avail cd A01 open"));

        assertThat(chat.last().text()).contains("未找到完全匹配");
        verify(fixture.catalog, never()).changeAvailability(any(), anyLong(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"avail", "avail cd A01", "avail cd A01 off", "avail c! A01 resting", "avail cd A01 open 1"})
    @DisplayName("非法语法、城市或营业状态不会触发检索")
    void invalidArguments(String line) {
        fixture.handler.handleCommand(command(ADMIN, line));

        assertThat(chat.last().text()).contains("/avail", "open|resting|unknown");
        verifyNoInteractions(fixture.catalog);
    }

    @Test
    @DisplayName("精确编号在后页时仍能定位，冲突后刷新原档案不会重放快捷写入")
    void refreshesExactTarget() {
        PageQuery second = PageQuery.of(1, PageQuery.MAX_SIZE);
        when(fixture.catalog.searchListings(CITY, "A01", FIRST))
                .thenReturn(new PageResult<>(List.of(SIMILAR), FIRST, 101));
        when(fixture.catalog.searchListings(CITY, "A01", second))
                .thenReturn(new PageResult<>(List.of(MATCH), second, 101));
        when(fixture.catalog.changeAvailability(ID, 6, AvailabilityStatus.RESTING, CITY, ADMIN.actor()))
                .thenThrow(new ConflictException("并发更新"));
        when(fixture.catalog.listingDetail(ID, CITY)).thenReturn(PUBLISHED);

        fixture.handler.handleCommand(command(ADMIN, "avail cd A01 resting"));

        assertThat(chat.last().text()).contains("409", "已被他人修改");
        assertThat(chat.action("↻ 刷新").expectedVersion()).isNull();
        fixture.click("↻ 刷新");
        assertThat(chat.action("🟡 休息").expectedVersion()).isEqualTo(7);
        verify(fixture.catalog).changeAvailability(ID, 6, AvailabilityStatus.RESTING, CITY, ADMIN.actor());
    }

    @Test
    @DisplayName("通过版本预检后仓储并发失败也能一键刷新")
    void handlesLateConflict() {
        fixture.open(PUBLISHED);
        when(fixture.catalog.changeAvailability(ID, 7, AvailabilityStatus.UNKNOWN, CITY, ADMIN.actor()))
                .thenThrow(new OptimisticLockingFailureException("不应回显"));

        fixture.click("⚪ 未知");

        assertThat(chat.last().text()).contains("已被他人修改").doesNotContain("不应回显");
        assertThat(chat.action("↻ 刷新").expectedVersion()).isNull();
    }
}
