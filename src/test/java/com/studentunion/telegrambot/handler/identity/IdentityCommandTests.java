package com.studentunion.telegrambot.handler.identity;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.identity.api.IdentityUserFilter;
import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("会员检索与管理员权限")
class IdentityCommandTests extends MemberCommandFixture {
    private final IdentityCommandHandler handler = new IdentityCommandHandler(identity, incentives, chat, presenter,
            links);

    @Nested
    @DisplayName("实时角色")
    class Authorization {
        @Test
        @DisplayName("只注册会员查询命令，审核员不能检索会员")
        void refusesReviewerCommand() {
            var request = new BotCommandContext(REVIEWER, message(1, "/user autumn"), "user", "autumn");

            assertThat(handler.commands()).containsExactly("user");
            assertThatThrownBy(() -> handler.handleCommand(request)).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(identity, incentives, conversations, callbacks, api);
        }

        @Test
        @DisplayName("失去管理角色后不能继续填写理由")
        void refusesReviewerReply() {
            var step = new BotConversation(handler.conversationSteps().iterator().next(),
                    JsonNodeFactory.instance.objectNode());
            var reply = new BotConversationContext(REVIEWER, message(2, "复核"), step);

            assertThatThrownBy(() -> handler.handleConversation(reply)).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(callbacks, conversations, identity);
        }

        @Test
        @DisplayName("失去管理角色后所有会员按钮均被拒绝")
        void refusesReviewerCallbacks() {
            for (String type : handler.callbackActions()) {
                var action = new BotCallbackAction(type, JsonNodeFactory.instance.objectNode(), null, null);
                BotCallbackContext original = click(action);
                var request = new BotCallbackContext(REVIEWER, original.query(), original.message(), action);

                assertThatThrownBy(() -> handler.handleCallback(request)).isInstanceOf(ForbiddenException.class);
            }
            verifyNoInteractions(identity, incentives, conversations, callbacks, api);
        }
    }

    @Test
    @DisplayName("无检索词时不查询全站会员")
    void rejectsEmptyQuery() {
        assertThatThrownBy(() -> handler.handleCommand(command("user", ""))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(identity, incentives, callbacks);
    }

    @Test
    @DisplayName("UUID 直查展示账号授权、绑定及余额，详情按钮不包含密码操作")
    void showsMemberCard() {
        stubDetail(MEMBER);

        handler.handleCommand(command("user", MEMBER.toString()));

        assertThat(card().text()).contains("autumn", "小秋", MEMBER.toString(), "ACTIVE", "版本 7",
                "MEMBER", "REVIEWER", "cd、cq", "Telegram 已绑定", "可用积分 110", "冻结积分 45", "信誉 9");
        assertThat(buttons()).extracting(InlineKeyboardButton::text)
                .containsExactly("📜 最近流水", "💰 积分/信誉调账", "🚫 停用", "🔑 踢出全部会话", "🔗 解绑 Telegram", "↻ 刷新", "🔍 查找会员",
                        "🌐 打开管理台", "← 返回首页");
        assertThat(buttons().stream().map(InlineKeyboardButton::url).filter(java.util.Objects::nonNull).findFirst()
                .orElseThrow()).isEqualTo(CONSOLE + "/admin/users/" + MEMBER);
        verify(identity, never()).searchUsers(any(), any());
    }

    @Test
    @DisplayName("Telegram 长编号按原文检索，唯一匹配时直出详情且不回显编号")
    void findsTelegramId() {
        String number = "900000000012345";
        PageQuery page = PageQuery.of(0, 10);
        when(identity.searchUsers(new IdentityUserFilter(number, null, null), page))
                .thenReturn(new PageResult<>(List.of(brief(MEMBER, "autumn")), page, 1));
        stubDetail(MEMBER);

        handler.handleCommand(command("user", number));

        assertThat(card().text()).contains(MEMBER.toString()).doesNotContain(number);
    }

    @Test
    @DisplayName("多个模糊命中只显示候选，选定后才查询对应会员详情与激励余额")
    void selectsCandidate() {
        PageQuery page = PageQuery.of(0, 10);
        when(identity.searchUsers(new IdentityUserFilter("aut", null, null), page))
                .thenReturn(new PageResult<>(List.of(brief(UUID.randomUUID(), "author"), brief(MEMBER, "autumn")),
                        page, 2));
        stubDetail(MEMBER);

        handler.handleCommand(command("user", "aut"));

        verify(identity, never()).userDetail(any());
        verifyNoInteractions(incentives);
        assertThat(buttons()).hasSize(3);
        BotCallbackAction selected = action("autumn · 小秋");
        assertThat(handler.callbackActions()).contains(selected.actionType());
        handler.handleCallback(click(selected));

        var detail = org.mockito.ArgumentCaptor.forClass(com.studentunion.telegrambot.client.TelegramText.class);
        verify(api).editMessageText(any(), detail.capture());
        assertThat(detail.getValue().text()).contains("autumn", MEMBER.toString());
    }

    @Test
    @DisplayName("本人卡片明确说明保护限制且只提供管理台链接")
    void omitsAllSelfLockoutButtons() {
        stubDetail(ADMIN.userId());

        handler.handleCommand(command("user", ADMIN.userId().toString()));

        assertThat(card().text()).contains("你的账号");
        assertThat(buttons()).extracting(InlineKeyboardButton::text).doesNotContain(
                "🚫 停用", "✅ 恢复", "🔑 踢出全部会话", "🔗 解绑 Telegram");
    }

    private void stubDetail(UUID id) {
        when(identity.userDetail(id)).thenReturn(member(id, "ACTIVE"));
        when(incentives.accountSnapshot(id)).thenReturn(new IncentiveAccountSnapshot(id, 110, 45, 9, List.of()));
    }
}
