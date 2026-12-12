package com.studentunion.telegrambot.handler.catalog;

import java.util.Optional;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.catalog.api.CatalogListingChange;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.telegrambot.client.TelegramApiException;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.handler.common.BotCommandChat;
import com.studentunion.telegrambot.state.BotConversation;

import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.CITY;
import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.ID;
import static com.studentunion.telegrambot.handler.catalog.CatalogCommandFixture.PUBLISHED;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.ADMIN;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.REVIEWER;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.input;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("档案下架的原因补录对话")
class CatalogCommandUnpublishTests {
    private final CatalogCommandFixture fixture = new CatalogCommandFixture();
    private final BotCommandChat chat = fixture.chat;

    @Test
    @DisplayName("点击后仅保存原目标和版本，不直接下架")
    void beginsConversation() {
        BotConversation step = begin();

        assertThat(fixture.handler.conversationSteps()).containsExactlyInAnyOrder(step.stepType(),
                "catalog.search.input");
        assertThat(step.payload().required("listingId").asString()).isEqualTo(ID.toString());
        assertThat(step.payload().required("cityCode").asString()).isEqualTo("cd");
        assertThat(step.payload().required("expectedVersion").longValue()).isEqualTo(7);
        assertThat(step.payload().toString()).doesNotContain("小雨", "reason", "VERIFIED");
        assertThat(chat.last().text()).contains("A01", "1–500", "/cancel");
        verify(fixture.catalog, never()).unpublishListing(any(), anyLong(), any(), any(), any());
    }

    @Test
    @DisplayName("已有活跃步骤时不以另一份档案覆盖它")
    void preservesActiveStep() {
        fixture.open(PUBLISHED);
        var active = new BotConversation("another.step", JsonNodeFactory.instance.objectNode());
        when(fixture.conversations.findActive(ADMIN)).thenReturn(Optional.of(active));

        fixture.click("下架");

        assertThat(chat.last().text()).contains("已有未完成", "/cancel");
        verify(fixture.conversations, never()).save(any(), any());
        verify(fixture.conversations, never()).clear(any());
    }

    @Test
    @DisplayName("补录提示发送失败时清理步骤，避免后续消息误触发下架")
    void clearsUndeliveredPrompt() {
        fixture.open(PUBLISHED);
        doThrow(mock(TelegramApiException.class)).when(chat.api()).editMessageText(any(), any(TelegramText.class));

        assertThatThrownBy(() -> fixture.click("下架")).isInstanceOf(TelegramApiException.class);

        verify(fixture.conversations).clear(ADMIN);
        verify(fixture.catalog, never()).unpublishListing(any(), anyLong(), any(), any(), any());
    }

    static Stream<String> invalidReasons() {
        return Stream.of("/ops", "私有路径 /private/asset", "", "\n \t　", "\u00a0", "超".repeat(501));
    }

    @ParameterizedTest
    @NullSource
    @MethodSource("invalidReasons")
    @DisplayName("非文本、全空白或超过 500 字时保留步骤，提醒重新填写")
    void retriesInvalidReason(@Nullable String text) {
        BotConversation step = begin();

        fixture.handler.handleConversation(new BotConversationContext(ADMIN, input(text), step));

        assertThat(chat.last().text()).contains("1–500", "/cancel");
        verify(fixture.conversations, never()).clear(any());
        verify(fixture.catalog, never()).unpublishListing(any(), anyLong(), any(), any(), any());
    }

    static Stream<String> validReasons() {
        return Stream.of("停", "  修改资料  ", "改".repeat(499) + "🌲");
    }

    @ParameterizedTest
    @MethodSource("validReasons")
    @DisplayName("有效补录按 Unicode 字符计数，以最初版本下架并结束对话")
    void completesConversation(String text) {
        BotConversation step = begin();
        when(fixture.catalog.unpublishListing(ID, 7, text.strip(), CITY, ADMIN.actor()))
                .thenReturn(new CatalogListingChange(ID, 8, "UNPUBLISHED", "VERIFIED"));

        fixture.handler.handleConversation(new BotConversationContext(ADMIN, input(text), step));

        verify(fixture.catalog, never()).unpublishListing(any(), anyLong(), any(), any(), any());
        assertThat(chat.action("确认下架").expectedVersion()).isEqualTo(7L);
        assertThat(chat.last().text()).contains("A01", "原因已收录").doesNotContain("原因 " + text.strip());

        fixture.click("确认下架");

        verify(fixture.catalog).unpublishListing(ID, 7, text.strip(), CITY, ADMIN.actor());
        verify(fixture.conversations).clear(ADMIN);
        assertThat(chat.last().text()).contains("已下架", "版本号：8").doesNotContain(text.strip());
    }

    @Test
    @DisplayName("补录前管理员角色被撤销，终止对话且不写入")
    void checksRoleBeforeReason() {
        BotConversation step = begin();

        fixture.handler.handleConversation(new BotConversationContext(REVIEWER, input("运营调整"), step));

        assertThat(chat.last().text()).contains("无权限");
        verify(fixture.conversations).clear(REVIEWER);
        verify(fixture.catalog, never()).unpublishListing(any(), anyLong(), any(), any(), any());
    }

    @Test
    @DisplayName("补录时目标已删除也清除步骤，异常交给分发器统一提示")
    void closesOnDeletedTarget() {
        BotConversation step = begin();
        when(fixture.catalog.unpublishListing(ID, 7, "撤下", CITY, ADMIN.actor()))
                .thenThrow(new ResourceNotFoundException("档案不存在"));
        var context = new BotConversationContext(ADMIN, input("撤下"), step);

        fixture.handler.handleConversation(context);
        assertThatThrownBy(() -> fixture.click("确认下架"))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(fixture.conversations).clear(ADMIN);
    }

    @Test
    @DisplayName("填写原因期间档案被修改时清除过期步骤，刷新不重放原因")
    void closesOnConflict() {
        BotConversation step = begin();
        when(fixture.catalog.unpublishListing(ID, 7, "运营调整", CITY, ADMIN.actor()))
                .thenThrow(new ConflictException("版本过时"));

        fixture.handler.handleConversation(new BotConversationContext(ADMIN, input("运营调整"), step));
        fixture.click("确认下架");

        verify(fixture.conversations).clear(ADMIN);
        assertThat(chat.last().text()).contains("409", "已被他人修改");
        assertThat(chat.action("↻ 刷新").payload().toString()).doesNotContain("运营调整", "expectedVersion");
        fixture.click("↻ 刷新");
        assertThat(chat.last().text()).contains("编号：<code>A01</code>");
        verify(fixture.catalog).unpublishListing(ID, 7, "运营调整", CITY, ADMIN.actor());
    }

    private BotConversation begin() {
        fixture.open(PUBLISHED);
        fixture.click("下架");
        ArgumentCaptor<BotConversation> step = ArgumentCaptor.forClass(BotConversation.class);
        verify(fixture.conversations).save(eq(ADMIN), step.capture());
        return step.getValue();
    }
}
