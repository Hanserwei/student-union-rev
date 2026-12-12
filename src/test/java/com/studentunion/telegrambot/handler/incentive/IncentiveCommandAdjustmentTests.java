package com.studentunion.telegrambot.handler.incentive;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import com.studentunion.identity.api.IdentityUserFilter;
import com.studentunion.incentive.api.AccountAdjustmentCommand;
import com.studentunion.incentive.api.ManualAdjustmentSnapshot;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.handler.BotCommandContext;
import com.studentunion.telegrambot.handler.BotConversationContext;
import com.studentunion.telegrambot.state.BotCallbackAction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("人工调账确认与幂等键")
class IncentiveCommandAdjustmentTests extends IncentiveCommandFixture {
    private static final String REASON = "处理争议账目";

    @ParameterizedTest
    @CsvSource({
            "points +, POINTS, CREDIT, 可用积分, +25",
            "points -, POINTS, DEBIT, 可用积分, -25",
            "rep +, REPUTATION, CREDIT, 信誉, +25",
            "rep -, REPUTATION, DEBIT, 信誉, -25"
    })
    @DisplayName("回复理由仅签发确认卡片，点击后按卡片上的账本、方向、金额和理由记账")
    void confirmsAdjustment(String input, String kind, String direction, String ledger, String signedAmount) {
        PageQuery page = PageQuery.of(0, PageQuery.MAX_SIZE);
        when(identity.searchUsers(new IdentityUserFilter("autumn", null, null), page))
                .thenReturn(new PageResult<>(List.of(brief(MEMBER, "autumn")), page, 1));
        handler.handleCommand(command("adjust", "autumn " + input + " 25"));
        verifyNoInteractions(incentives);
        assertThat(buttons()).extracting(button -> button.text()).containsExactly("← 返回首页");
        BotConversationContext inputStep = reply(REASON);
        assertThat(handler.conversationSteps()).contains(inputStep.conversation().stepType());

        handler.handleConversation(inputStep);

        verifyNoInteractions(incentives);
        verify(conversations).clear(ADMIN);
        BotCallbackAction action = action("确认执行");
        assertThat(handler.callbackActions()).contains(action.actionType());
        assertThat(action.idempotencyKey()).isNotBlank().hasSizeLessThanOrEqualTo(80);
        assertThat(card().text()).contains("确认", MEMBER.toString(), "autumn", ledger, signedAmount)
                .doesNotContain(REASON)
                .doesNotContain(action.idempotencyKey());
        assertThat(buttons().getFirst().callbackData()).startsWith("cb:").doesNotContain(REASON,
                action.idempotencyKey());
        var expected = new AccountAdjustmentCommand(kind, direction, 25, action.idempotencyKey(), REASON);
        long after = "CREDIT".equals(direction) ? 125 : 75;
        when(incentives.adjustAccount(MEMBER, expected, ADMIN.actor()))
                .thenReturn(new ManualAdjustmentSnapshot(UUID.randomUUID(), MEMBER, kind, direction, 25, 100, after));

        handler.handleCallback(click(action));

        verify(incentives).adjustAccount(MEMBER, expected, ADMIN.actor());
    }

    @Test
    @DisplayName("直接重放已认领的同一确认动作仍使用回调表内的原键")
    void retriesWithStoredKey() {
        BotCallbackAction action = confirm();
        var receipt = new ManualAdjustmentSnapshot(UUID.randomUUID(), MEMBER, "POINTS", "CREDIT", 25, 0, 25);
        when(incentives.adjustAccount(eq(MEMBER), any(), eq(ADMIN.actor()))).thenReturn(receipt);

        handler.handleCallback(click(action));
        handler.handleCallback(click(action));

        ArgumentCaptor<AccountAdjustmentCommand> sent = ArgumentCaptor.forClass(AccountAdjustmentCommand.class);
        verify(incentives, times(2)).adjustAccount(eq(MEMBER), sent.capture(), eq(ADMIN.actor()));
        assertThat(sent.getAllValues()).extracting(AccountAdjustmentCommand::idempotencyKey)
                .containsExactly(action.idempotencyKey(), action.idempotencyKey()).doesNotContainNull();
    }

    @Test
    @DisplayName("重复投递同一理由步骤复用签发键，相同参数的新命令独立记账")
    void bindsKeyToOriginalMessage() {
        BotCallbackAction first = confirm();
        handler.handleConversation(reply(REASON));
        BotCallbackAction retried = action("确认执行");

        String input = MEMBER + " points + 25";
        handler.handleCommand(new BotCommandContext(ADMIN, message(40, "/adjust " + input), "adjust", input));
        handler.handleConversation(reply(REASON));

        assertThat(retried.idempotencyKey()).isEqualTo(first.idempotencyKey());
        assertThat(action("确认执行").idempotencyKey()).isNotEqualTo(first.idempotencyKey());
        verifyNoInteractions(incentives);
    }

    @Test
    @DisplayName("确认动作缺少已存业务键时不得现场补键")
    void rejectsMissingKey() {
        BotCallbackAction issued = confirm();
        var invalid = new BotCallbackAction(issued.actionType(), issued.payload(), null, null);

        assertThatThrownBy(() -> handler.handleCallback(click(invalid))).isInstanceOf(ConflictException.class);
        verifyNoInteractions(incentives);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "autumn points +", "autumn cash + 3", "autumn rep * 3", "autumn rep - 0",
            "autumn points + -2", "autumn rep + 1.3", "autumn points + 9223372036854775808", "autumn rep + 3 extra"})
    @DisplayName("缺参、错误账本或方向、非正整数和溢出金额都不能进入对话")
    void rejectsInvalidArguments(String arguments) {
        assertThatThrownBy(() -> handler.handleCommand(command("adjust", arguments)))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(identity, incentives, callbacks, conversations);
    }

    static Stream<@Nullable String> invalidReasons() {
        return Stream.of(null, " ", "字".repeat(501), "/adjust autumn points + 25");
    }

    @ParameterizedTest
    @MethodSource("invalidReasons")
    @DisplayName("无效理由保留待回复步骤，不签发调账按钮")
    void retainsStep(@Nullable String reason) {
        start();
        BotConversationContext step = reply(reason);

        assertThatThrownBy(() -> handler.handleConversation(step)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(incentives);
        assertThat(buttons()).extracting(button -> button.text()).containsExactly("← 返回首页");
        verify(conversations, never()).clear(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 500})
    @DisplayName("理由长度上下界均可以进入确认")
    void acceptsReasonBoundaries(int length) {
        start();
        String reason = "查".repeat(length);

        handler.handleConversation(reply(reason));

        assertThat(action("确认执行").payload().get("reason").stringValue()).isEqualTo(reason);
        verifyNoInteractions(incentives);
    }

    private void start() {
        when(identity.userDetail(MEMBER)).thenReturn(member(MEMBER, "ACTIVE"));
        handler.handleCommand(command("adjust", MEMBER + " points + 25"));
    }

    private BotCallbackAction confirm() {
        start();
        handler.handleConversation(reply(REASON));
        return action("确认执行");
    }

    @Test
    @DisplayName("理由按 Unicode 码点保留 500 字，额外一个字符即拒绝")
    void countsCodePoints() {
        start();
        String reason = "核".repeat(499) + "🌲";
        assertThatThrownBy(() -> handler.handleConversation(reply(reason + "字")))
                .isInstanceOf(BusinessException.class);

        handler.handleConversation(reply(reason));

        assertThat(action("确认执行").payload().get("reason").stringValue()).isEqualTo(reason);
    }
}
