package com.studentunion.telegrambot.handler.identity;

import java.util.List;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.handler.BotCallbackContext;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.state.BotCallbackAction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("会员治理的理由、确认与执行边界")
class IdentityCommandGovernanceTests extends MemberCommandFixture {
    private static final String REASON = "设备异常，已核对";
    private final IdentityCommandHandler handler = new IdentityCommandHandler(identity, incentives, chat, presenter,
            links);

    @ParameterizedTest
    @EnumSource(GovernanceOperation.class)
    @DisplayName("四种治理操作均需先填理由再确认，执行时保留原版本及当前审计主体")
    void executesOnlyAfterConfirmation(GovernanceOperation operation) {
        BotCallbackAction start = startButton(operation);
        handler.handleCallback(click(start));
        BotConversationContext reply = reply(REASON);
        assertThat(handler.conversationSteps()).contains(reply.conversation().stepType());

        handler.handleConversation(reply);

        verify(conversations, never()).clear(ADMIN);
        verify(identity).userDetail(MEMBER);
        verifyNoMoreInteractions(identity);
        assertThat(card().text()).contains("确认", operation.label(), "autumn", MEMBER.toString()).doesNotContain(REASON);
        BotCallbackAction confirmed = action("确认执行");
        assertThat(handler.callbackActions()).contains(confirmed.actionType());
        assertThat(confirmed.expectedVersion()).isEqualTo(start.expectedVersion());

        handler.handleCallback(click(confirmed));

        verify(conversations).clear(ADMIN);

        switch (operation) {
            case SUSPEND -> verify(identity).suspend(MEMBER, 7, REASON, ADMIN.actor());
            case ACTIVATE -> verify(identity).activate(MEMBER, 7, REASON, ADMIN.actor());
            case REVOKE_SESSIONS -> verify(identity).revokeSessions(MEMBER, REASON, ADMIN.actor());
            case UNBIND_TELEGRAM -> verify(identity).unbindTelegram(MEMBER, 7, REASON, ADMIN.actor());
        }
        verifyNoMoreInteractions(identity);
    }

    @ParameterizedTest
    @EnumSource(value = GovernanceOperation.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVATE")
    @DisplayName("即使拿到针对本人的旧按钮，也不能进入理由提示")
    void refusesSelfBeforePrompt(GovernanceOperation operation) {
        BotCallbackContext self = asTarget(startButton(operation));

        assertThatThrownBy(() -> handler.handleCallback(self)).isInstanceOf(ConflictException.class);
        verify(conversations, never()).save(any(), any());
    }

    @ParameterizedTest
    @EnumSource(value = GovernanceOperation.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVATE")
    @DisplayName("执行前再次阻止自停用、自吊销和自解绑，不依赖按钮是否可见")
    void refusesSelfAtExecution(GovernanceOperation operation) {
        handler.handleCallback(click(startButton(operation)));
        handler.handleConversation(reply(REASON));
        BotCallbackContext self = asTarget(action("确认执行"));

        assertThatThrownBy(() -> handler.handleCallback(self)).isInstanceOf(ConflictException.class);
        verify(identity).userDetail(MEMBER);
        verifyNoMoreInteractions(identity);
    }

    static Stream<@Nullable String> invalidReasons() {
        return Stream.of(null, "", "  \t", "字".repeat(501), "token=测试凭据", "联系 a@example.org");
    }

    @ParameterizedTest
    @MethodSource("invalidReasons")
    @DisplayName("非法理由不生成确认按钮，对话可继续输入")
    void retainsStep(@Nullable String reason) {
        handler.handleCallback(click(startButton(GovernanceOperation.SUSPEND)));
        BotConversationContext input = reply(reason);

        assertThatThrownBy(() -> handler.handleConversation(input)).isInstanceOf(BusinessException.class);
        verify(conversations, never()).clear(any());
        verify(identity).userDetail(MEMBER);
        verifyNoMoreInteractions(identity);
        assertThat(buttons()).noneMatch(button -> button.text().equals("确认执行"));
    }

    @Test
    @DisplayName("缺少原版本的解绑确认不得使用默认版本或重新查版本")
    void refusesMissingVersion() {
        handler.handleCallback(click(startButton(GovernanceOperation.UNBIND_TELEGRAM)));
        handler.handleConversation(reply(REASON));
        BotCallbackAction issued = action("确认执行");
        var invalid = new BotCallbackAction(issued.actionType(), issued.payload(), null, null);

        assertThatThrownBy(() -> handler.handleCallback(click(invalid))).isInstanceOf(ConflictException.class);
        verify(identity).userDetail(MEMBER);
        verifyNoMoreInteractions(identity);
    }

    private BotCallbackAction startButton(GovernanceOperation operation) {
        String status = operation == GovernanceOperation.ACTIVATE ? "SUSPENDED" : "ACTIVE";
        when(identity.userDetail(MEMBER)).thenReturn(member(MEMBER, status));
        when(incentives.accountSnapshot(MEMBER)).thenReturn(new IncentiveAccountSnapshot(MEMBER, 0, 0, 0, List.of()));

        handler.handleCommand(command("user", MEMBER.toString()));
        BotCallbackAction start = action(operation.label());
        assertThat(handler.callbackActions()).contains(start.actionType());
        return start;
    }

    /** 在处理器边界模拟目标本人操作，验证独立于存储层令牌归属检查的第二道限制。 */
    private static BotCallbackContext asTarget(BotCallbackAction action) {
        BotCallbackContext original = click(action);
        return new BotCallbackContext(admin(MEMBER), original.query(), original.message(), action);
    }
}
