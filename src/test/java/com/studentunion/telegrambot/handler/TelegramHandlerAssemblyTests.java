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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityUserSnapshot;
import com.studentunion.incentive.api.AccountAdjustmentCommand;
import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.api.ManualAdjustmentSnapshot;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.region.api.RegionOpsPort;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.shared.audit.AdminAuditQueryService;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.state.BotCallbackAction;
import com.studentunion.telegrambot.state.BotSpeechCounterStore;
import com.studentunion.telegrambot.testsupport.AdminCommandChat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 走实际 Bean 扫描、身份上下文和分发器，点击上一轮签发的真实令牌，不直接调用任一处理器。 */
@DisplayName("全部 Telegram 处理器与群发言监听器装配")
class TelegramHandlerAssemblyTests {
    private static final UUID MEMBER = UUID.randomUUID();
    private static final String REASON = "复核历史差额";

    private final IdentityOpsPort identity = mock();
    private final IncentiveOpsPort incentives = mock();
    private final BotSpeechCounterStore counters = mock();
    private final ReviewCityAuthorizer cities = mock();
    private final ModulithEventOpsService events = mock();
    private final AdminCommandChat chat = new AdminCommandChat(null, identity, incentives, counters, cities, events,
            mock(RegionOpsPort.class), mock(CatalogOpsPort.class), mock(PublicListingLookup.class),
            mock(ContentOpsPort.class), mock(MediaOpsPort.class), mock(ReportOpsPort.class),
            mock(AuctionOpsPort.class), mock(AdminAuditQueryService.class));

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
            assertThat(callbacks()).hasSize(43).doesNotHaveDuplicates();
            List<String> steps = chat.handlers().stream().flatMap(handler -> handler.conversationSteps().stream())
                    .toList();
            assertThat(steps).hasSize(9).doesNotHaveDuplicates().doesNotContainAnyElementsOf(callbacks());
            assertThat(Stream.concat(steps.stream(), callbacks().stream()))
                    .allMatch(name -> name.matches("[a-z_]+(\\.[a-z_]+)+"))
                    .noneMatch(name -> name.matches(".*(verify|approve|password).*"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"/start", "/help"})
        @DisplayName("管理员帮助与实际指令逐条对齐，所有快捷按钮都能路由")
        void showsAllCommands(String command) {
            String menu = chat.send(command);
            List<String> expected = Stream.concat(commands().stream(), Stream.of("cancel")).toList();

            assertThat(menuCommands(menu)).containsExactlyInAnyOrderElementsOf(expected);
            assertThat(chat.buttons()).hasSize(expected.size() - 3)
                    .extracting(InlineKeyboardButton::text).doesNotHaveDuplicates();
            for (InlineKeyboardButton button : chat.buttons()) {
                BotCallbackAction action = chat.issued(Objects.requireNonNull(button.callbackData()));
                assertThat(callbacks()).contains(action.actionType());
                if (action.payload().has("command")) {
                    assertThat(commands()).contains(action.payload().required("command").asString());
                }
            }
        }

        @Test
        @DisplayName("从管理员降为审核员时拒绝旧运维按钮，新菜单只保留通用和审核入口")
        void reauthorizesMenu() {
            chat.send("/start");
            chat.revokeAdmin();

            assertThat(chat.click("事件与媒体运维")).contains("权限不足");
            verifyNoInteractions(events);
            assertThat(menuCommands(chat.send("/help"))).containsExactlyInAnyOrder(
                    "start", "help", "stats", "whoami", "cancel", "review", "report", "listing_review");
            when(cities.grantedCities(chat.actor())).thenReturn(Set.of(new CityCode("cd"), new CityCode("cq")));
            assertThat(chat.click("审核工作台")).contains("请选择审核城市");
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).containsExactly("cd", "cq");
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

            verify(counters).increment(81, AdminCommandChat.NOW);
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
            assertThat(chat.click("停用账号")).contains("理由");
            assertThat(chat.send("/ops")).contains("理由");
            assertThat(chat.send(REASON)).contains("请确认", REASON);
            verify(identity, never()).suspend(any(), anyLong(), any(), any());
            verifyNoInteractions(events);

            assertThat(chat.click("确认执行")).contains("409", "刷新");
            assertThat(chat.click("刷新会员")).contains("版本 8").doesNotContain(REASON);

            verify(identity).suspend(MEMBER, 7, REASON, chat.actor());
            verify(identity, never()).suspend(any(), eq(8L), any(), any());
        }

        @Test
        @DisplayName("调账只使用签发确认令牌时的幂等键，重复点击不再记账")
        void postsOnlyOnce() {
            when(identity.userDetail(MEMBER)).thenReturn(member(7));
            chat.send("/adjust " + MEMBER + " points + 25");
            assertThat(chat.send(REASON)).contains("请确认", REASON);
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

        private static IdentityUserSnapshot member(long version) {
            return new IdentityUserSnapshot(MEMBER, "autumn", "小秋", "ACTIVE", Set.of(ActorRole.MEMBER),
                    Set.of(), true, Instant.EPOCH, 2, 0, 0, version);
        }
    }
}
