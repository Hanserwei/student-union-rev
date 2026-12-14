package com.studentunion.telegrambot.handler;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.studentunion.identity.api.IdentityUserBrief;
import com.studentunion.identity.api.IdentityUserSnapshot;
import com.studentunion.incentive.api.AccountAdjustmentCommand;
import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.incentive.api.ManualAdjustmentSnapshot;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotNavigation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 走实际 Bean 扫描、身份上下文和分发器，点击上一轮签发的真实令牌，不直接调用任一处理器。 */
@DisplayName("全部 Telegram 处理器与群发言监听器装配")
class TelegramHandlerAssemblyTests extends TelegramWorkspaceFixture {
    private static final UUID MEMBER = UUID.randomUUID();
    private static final String REASON = "复核历史差额";

    @Nested
    @DisplayName("路由和角色菜单")
    class Routes {
        @Test
        @DisplayName("八个处理器全部装配，命令、回调和步骤无重名或禁用操作")
        void registersAllRoutes() {
            assertThat(chat.handlers()).hasSize(8);
            assertThat(commands()).containsExactlyInAnyOrder("start", "help", "whoami", "stats",
                    "review", "report", "listing_review", "listing", "avail", "collections",
                    "notices", "announcements", "entertainments", "report_pin", "user", "account",
                    "adjust", "rank", "auctions", "auction", "ops");
            assertThat(callbacks()).hasSize(53).doesNotHaveDuplicates().contains(BotNavigation.REPORT_PIN);
            List<String> steps = chat.handlers().stream().flatMap(handler -> handler.conversationSteps().stream())
                    .toList();
            assertThat(steps).hasSize(12).doesNotHaveDuplicates().doesNotContainAnyElementsOf(callbacks());
            assertThat(Stream.concat(steps.stream(), callbacks().stream()))
                    .allMatch(name -> name.matches("[a-z_]+(\\.[a-z_]+)+"))
                    .noneMatch(name -> name.matches(".*(verify|approve|password).*"));
        }

        @Test
        @DisplayName("命令速查包含全部快捷指令，文字卡返回首页时新发照片")
        void showsAllCommands() {
            dashboard();
            String menu = chat.send("/help");
            assertThat(chat.method()).isEqualTo("sendMessage");
            List<String> expected = Stream.concat(commands().stream(), Stream.of("cancel")).toList();
            assertThat(menuCommands(menu)).containsExactlyInAnyOrderElementsOf(expected);
            assertThat(chat.click("← 返回首页")).contains("运营工作台").doesNotContain("/user");
            assertThat(chat.method()).isEqualTo("sendPhoto");
            assertThat(chat.rows()).hasSize(4).allSatisfy(row -> assertThat(row).hasSize(2));
            for (InlineKeyboardButton button : chat.buttons()) {
                if (button.callbackData() != null) {
                    BotCallbackAction action = chat.issued(button.callbackData());
                    assertThat(callbacks()).contains(action.actionType());
                    assertThat(BotNavigation.reusable(action)).isTrue();
                }
            }
        }

        @Test
        @DisplayName("从管理员降为审核员时拒绝旧运维按钮，新菜单只保留通用和审核入口")
        void reauthorizesMenu() {
            dashboard();
            chat.send("/start");
            chat.revokeAdmin();

            assertThat(chat.click("⚙️ 系统运维")).contains("权限不足");
            verify(events).stats();
            assertThat(menuCommands(chat.send("/help"))).containsExactlyInAnyOrder(
                    "start", "help", "stats", "whoami", "cancel", "review", "report", "listing_review");
            chat.click("← 返回首页");
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text)
                    .containsExactly("📋 审核中心", "👤 我的身份", "↻ 刷新", "🌐 打开审核台");
        }

        @Test
        @DisplayName("白名单群中所有已注册指令均不鉴权、不计数，普通发言只产生一条计数")
        void isolatesManagementFromSpeech() {
            for (String name : commands()) {
                chat.groupMessage(" /" + name + "@union_bot");
            }
            chat.groupMessage("/cancel");
            verifyNoInteractions(counters, identity, incentives, events);

            chat.groupMessage("群内普通发言");

            verify(counters).collect(any());
        }

        private List<String> commands() {
            return chat.handlers().stream().flatMap(handler -> handler.commands().stream()).toList();
        }

        private List<String> callbacks() {
            return chat.handlers().stream().flatMap(handler -> handler.callbackActions().stream()).toList();
        }

        private static List<String> menuCommands(String text) {
            return text.lines().filter(line -> line.startsWith("/")).map(line -> line.substring(1, line.indexOf(' ')))
                    .toList();
        }
    }

    @Nested
    @DisplayName("跨处理器的写入和重放")
    class Confirmations {
        @Test
        @DisplayName("旧版本停用冲突后刷新只重读当前会员，原理由和确认不能自动重放")
        void refreshesWithoutRetry() {
            when(identity.userDetail(MEMBER)).thenReturn(member(7), member(8));
            when(incentives.accountSnapshot(MEMBER))
                    .thenReturn(new IncentiveAccountSnapshot(MEMBER, 0, 0, 0, List.of()));
            when(identity.suspend(MEMBER, 7, REASON, chat.actor())).thenThrow(new ConflictException("版本已变更"));
            assertThat(chat.send("/user " + MEMBER)).contains("版本 7");
            assertThat(chat.click("🚫 停用")).contains("理由");
            assertThat(chat.send("/ops")).contains("理由");
            assertThat(chat.send(REASON)).contains("请确认").doesNotContain(REASON);
            verify(identity, never()).suspend(any(), anyLong(), any(), any());
            verifyNoInteractions(events);

            assertThat(chat.click("确认执行")).contains("409", "刷新");
            assertThat(chat.click("↻ 刷新")).contains("版本 8").doesNotContain(REASON);

            verify(identity).suspend(MEMBER, 7, REASON, chat.actor());
            verify(identity, never()).suspend(any(), eq(8L), any(), any());
        }

        @Test
        @DisplayName("待确认时普通消息不会重新签发按钮，返回首页后原停用卡不可执行")
        void leavingConfirmationInvalidatesCard() {
            dashboard();
            when(identity.userDetail(MEMBER)).thenReturn(member(7));
            when(incentives.accountSnapshot(MEMBER))
                    .thenReturn(new IncentiveAccountSnapshot(MEMBER, 0, 0, 0, List.of()));
            chat.send("/user " + MEMBER);
            chat.click("🚫 停用");
            chat.send(REASON);
            String confirm = Objects.requireNonNull(chat.buttons().getFirst().callbackData());
            String home = Objects.requireNonNull(chat.buttons().getLast().callbackData());

            assertThat(chat.send("再次输入")).contains("/cancel");
            chat.clickToken(home);

            assertThat(chat.clickToken(confirm)).contains("失效");
            verify(identity, never()).suspend(any(), anyLong(), any(), any());
        }

        @Test
        @DisplayName("调账只使用签发确认令牌时的幂等键，重复点击不再记账")
        void postsOnlyOnce() {
            when(identity.userDetail(MEMBER)).thenReturn(member(7));
            chat.send("/adjust " + MEMBER + " points + 25");
            assertThat(chat.send(REASON)).contains("请确认").doesNotContain(REASON);
            String token = Objects.requireNonNull(chat.buttons().getFirst().callbackData());
            String key = chat.issued(token).idempotencyKey();
            assertThat(key).startsWith("tg-adjust:");
            var command = new AccountAdjustmentCommand("POINTS", "CREDIT", 25, Objects.requireNonNull(key), REASON);
            when(incentives.adjustAccount(MEMBER, command, chat.actor()))
                    .thenReturn(new ManualAdjustmentSnapshot(UUID.randomUUID(), MEMBER, "POINTS", "CREDIT", 25, 0, 25));
            verify(incentives, never()).adjustAccount(any(), any(), any());

            assertThat(chat.clickToken(token)).contains("调账已入账").doesNotContain(key);
            assertThat(chat.clickToken(token)).contains("已使用");

            verify(incentives).adjustAccount(MEMBER, command, chat.actor());
        }

        @Test
        @DisplayName("由昵称候选进入账户，查看流水后分步调账，金额消息固定唯一业务键")
        void guidedAdjustment() {
            dashboard();
            var candidate = new IdentityUserBrief(MEMBER, "autumn", "小秋", "ACTIVE", Set.of(ActorRole.MEMBER), true, 7);
            when(identity.searchUsers(any(), any()))
                    .thenReturn(new PageResult<>(List.of(candidate), PageQuery.of(0, 10), 1));
            when(identity.userDetail(MEMBER)).thenReturn(member(7));
            when(incentives.accountSnapshot(MEMBER))
                    .thenReturn(new IncentiveAccountSnapshot(MEMBER, 20, 5, 7, List.of()));
            chat.send("/start");
            chat.click("👤 会员与积分");
            chat.click("🔍 查找会员");
            chat.send("小秋");
            assertThat(chat.click("autumn · 小秋")).contains("会员详情", "冻结积分 5");
            assertThat(chat.method()).isEqualTo("editMessageMedia");
            assertThat(chat.click("📜 最近流水")).contains("最近 5 条");
            assertThat(chat.method()).isEqualTo("editMessageCaption");
            chat.click("← 返回会员卡");
            chat.click("💰 积分/信誉调账");
            chat.click("信誉");
            chat.click("增加");
            assertThat(chat.send("0")).contains("正整数");
            assertThat(chat.send("25")).contains("理由");
            assertThat(chat.send(REASON)).contains("信誉", "+25").doesNotContain(REASON);
            assertThat(chat.method()).isEqualTo("editMessageCaption");

            String token = Objects.requireNonNull(chat.buttons().getFirst().callbackData());
            String key = Objects.requireNonNull(chat.issued(token).idempotencyKey());
            var command = new AccountAdjustmentCommand("REPUTATION", "CREDIT", 25, key, REASON);
            when(incentives.adjustAccount(MEMBER, command, chat.actor()))
                    .thenReturn(
                            new ManualAdjustmentSnapshot(UUID.randomUUID(), MEMBER, "REPUTATION", "CREDIT", 25, 7, 32));

            assertThat(chat.clickToken(token)).contains("7 → 32").doesNotContain(REASON, key);
            assertThat(chat.clickToken(token)).contains("已使用");
            verify(incentives).adjustAccount(MEMBER, command, chat.actor());
        }

        private static IdentityUserSnapshot member(long version) {
            return new IdentityUserSnapshot(MEMBER, "autumn", "小秋", "ACTIVE", Set.of(ActorRole.MEMBER),
                    Set.of(), true, Instant.EPOCH, 2, 0, 0, version);
        }
    }
}
