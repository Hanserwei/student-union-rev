package com.studentunion.telegrambot.handler.incentive;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.identity.api.IdentityUserFilter;
import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.incentive.api.PointsLedgerSummary;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotConversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("激励指令权限与账户核对")
class IncentiveCommandTests extends IncentiveCommandFixture {
    @Nested
    @DisplayName("仅限管理员")
    class Authorization {
        @ParameterizedTest
        @ValueSource(strings = {"account", "rank", "adjust"})
        @DisplayName("审核员在解析参数和查询业务数据前即被拒绝")
        void refusesReviewerCommand(String name) {
            var request = new BotCommandContext(REVIEWER, message(1, "/" + name), name, "");

            assertThat(handler.commands()).contains(name);
            assertThatThrownBy(() -> handler.handleCommand(request)).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(identity, incentives, callbacks, conversations, api);
        }

        @Test
        @DisplayName("丢失管理员权限后不能签发调账确认按钮")
        void refusesReviewerReply() {
            var step = new BotConversation(handler.conversationSteps().iterator().next(),
                    JsonNodeFactory.instance.objectNode());
            var request = new BotConversationContext(REVIEWER, message(2, "复核"), step);

            assertThatThrownBy(() -> handler.handleConversation(request)).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(identity, incentives, callbacks, conversations, api);
        }

        @Test
        @DisplayName("过往签发的调账与补结按钮不能代替当前角色")
        void refusesReviewerCallbacks() {
            for (String type : handler.callbackActions()) {
                var action = new BotCallbackAction(type, JsonNodeFactory.instance.objectNode(), null, null);
                BotCallbackContext original = click(action);
                var request = new BotCallbackContext(REVIEWER, original.query(), original.message(), action);

                assertThatThrownBy(() -> handler.handleCallback(request)).isInstanceOf(ForbiddenException.class);
            }
            verifyNoInteractions(identity, incentives, callbacks, conversations, api);
        }
    }

    @Test
    @DisplayName("多个候选中精确匹配完整用户名，展示余额、五笔倒序流水和管理台链接")
    void matchesAccountByUsername() {
        PageQuery page = PageQuery.of(0, PageQuery.MAX_SIZE);
        when(identity.searchUsers(new IdentityUserFilter("Autumn", null, null), page))
                .thenReturn(new PageResult<>(List.of(brief(UUID.randomUUID(), "autumn2"), brief(MEMBER, "autumn")),
                        page, 2));
        List<PointsLedgerSummary> entries = IntStream.rangeClosed(1, 5)
                .mapToObj(index -> new PointsLedgerSummary(UUID.randomUUID(), "AUCTION_FREEZE",
                        -index, index, NOW.minusSeconds(index)))
                .toList();
        when(incentives.accountSnapshot(MEMBER)).thenReturn(new IncentiveAccountSnapshot(MEMBER, 120, 15, 8, entries));

        handler.handleCommand(command("account", "Autumn"));

        assertThat(card().text()).contains("autumn", MEMBER.toString(), "可用积分 120", "冻结积分 15", "信誉余额 8")
                .containsSubsequence("可用 -1 · 冻结 +1", "可用 -2", "可用 -3", "可用 -4", "可用 -5 · 冻结 +5");
        assertThat(buttons().stream().map(button -> button.url()).filter(java.util.Objects::nonNull).findFirst()
                .orElseThrow()).isEqualTo(CONSOLE + "/admin/incentives/accounts/" + MEMBER);
        verifyNoInteractions(conversations);
        assertThat(buttons()).extracting(button -> button.text()).contains("← 返回会员卡", "← 返回首页");
    }

    @Test
    @DisplayName("较早注册的完整用户名排在第二页时仍能精确核账")
    void locatesOlderMember() {
        var filter = new IdentityUserFilter("autumn", null, null);
        PageQuery first = PageQuery.of(0, PageQuery.MAX_SIZE);
        PageQuery second = PageQuery.of(1, PageQuery.MAX_SIZE);
        when(identity.searchUsers(filter, first)).thenReturn(new PageResult<>(
                IntStream.range(0, first.size()).mapToObj(i -> brief(UUID.randomUUID(), "autumn" + i)).toList(),
                first, first.size() + 1));
        when(identity.searchUsers(filter, second)).thenReturn(
                new PageResult<>(List.of(brief(MEMBER, "autumn")), second, first.size() + 1));
        when(incentives.accountSnapshot(MEMBER)).thenReturn(new IncentiveAccountSnapshot(MEMBER, 2, 0, 0, List.of()));

        handler.handleCommand(command("account", "autumn"));

        assertThat(card().text()).contains(MEMBER.toString(), "可用积分 2");
    }

    @Test
    @DisplayName("UUID 定位停用账号仍可核对零余额与空流水")
    void showsEmptyAccount() {
        when(identity.userDetail(MEMBER)).thenReturn(member(MEMBER, "SUSPENDED"));
        when(incentives.accountSnapshot(MEMBER)).thenReturn(new IncentiveAccountSnapshot(MEMBER, 0, 0, 0, List.of()));

        handler.handleCommand(command("account", MEMBER.toString()));

        assertThat(card().text()).contains(MEMBER.toString(), "可用积分 0", "暂无流水");
    }

    @ParameterizedTest
    @ValueSource(strings = {"account", "adjust"})
    @DisplayName("只有一条模糊命中也不将相似用户名当成核账或调账目标")
    void refusesPartialMatch(String name) {
        PageQuery page = PageQuery.of(0, PageQuery.MAX_SIZE);
        when(identity.searchUsers(new IdentityUserFilter("aut", null, null), page))
                .thenReturn(new PageResult<>(List.of(brief(MEMBER, "autumn")), page, 1));
        String arguments = name.equals("account") ? "aut" : "aut points + 7";

        assertThatThrownBy(() -> handler.handleCommand(command(name, arguments))).isInstanceOf(BusinessException.class);
        verifyNoInteractions(incentives, conversations, callbacks);
    }
}
