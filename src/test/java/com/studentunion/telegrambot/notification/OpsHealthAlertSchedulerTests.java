package com.studentunion.telegrambot.notification;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;

import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.auction.api.AuctionStatsSnapshot;
import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.api.IncentiveStatsSnapshot;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.media.api.MediaStatsSnapshot;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.shared.system.PublicationStats;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.notification.alert.BotAlert;
import com.studentunion.telegrambot.notification.alert.BotAlertClaim;
import com.studentunion.telegrambot.notification.alert.BotAlertState;
import com.studentunion.telegrambot.notification.alert.BotAlertStateRepository;
import com.studentunion.telegrambot.security.BotSecurityContextRunner;

import static com.studentunion.telegrambot.testsupport.BotTestOperators.operator;
import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Telegram 运维健康告警")
class OpsHealthAlertSchedulerTests {
    private static final String CONSOLE = "https://console.example.org/console";
    private static final long ADMIN = 301;
    private static final long REVIEWER = 302;
    private static final BotAlert ACTIVE = new BotAlert("ops-health", "1/2/3/4/5");

    private static final BotAlertClaim CLAIM = new BotAlertClaim(ACTIVE, UUID.randomUUID(), Set.of());
    private static final BotAlertState STATE = new BotAlertState(ACTIVE, CLAIM.generation(), false);
    private final TelegramOperatorLookup operators = mock();
    private final BotSecurityContextRunner security = new BotSecurityContextRunner();
    private final BotAlertStateRepository alerts = mock();
    private final TelegramApiClient api = mock();
    private final ModulithEventOpsService events = mock();
    private final MediaOpsPort media = mock();
    private final IncentiveOpsPort incentives = mock();
    private final AuctionOpsPort auctions = mock();
    private final OpsHealthReader reader = new OpsHealthReader(events, media, incentives, auctions);
    private final ConsoleLinkBuilder links = new ConsoleLinkBuilder(
            properties(Map.of("app.telegram-bot.console-base-url", CONSOLE)));
    private final BotNotificationSender sender = new BotNotificationSender(api, links,
            mock(), properties(Map.of()));
    private final OpsHealthAlertScheduler scheduler = new OpsHealthAlertScheduler(
            operators, security, reader, alerts, sender);

    @BeforeEach
    void healthyWithNormalActivity() {
        when(alerts.renew(any())).thenReturn(true);
        UUID id = UUID.randomUUID();
        var actor = new CurrentUser(id.toString(), Set.of(ActorRole.ADMIN));
        when(operators.activeAdminTelegramUserIds()).thenReturn(List.of(ADMIN));
        when(operators.findActiveOperator(ADMIN))
                .thenReturn(Optional.of(new TelegramOperator(id, "admin", "管理员", actor, ADMIN)));
        when(events.stats()).thenReturn(new PublicationStats(37, 0, 32, 0, 200));
        when(media.stats(null)).thenReturn(new MediaStatsSnapshot(42, 50, 0, 8, 9, 12));
        when(incentives.stats()).thenReturn(new IncentiveStatsSnapshot(
                9, BigInteger.ONE, BigInteger.ZERO, 6, 2, 0, null));
        when(auctions.stats()).thenReturn(new AuctionStatsSnapshot(31, 23, 0, 20, 3, BigInteger.ONE));
    }

    @ParameterizedTest
    @CsvSource({"false,false,0", "true,false,0", "false,true,0", "true,true,1"})
    @DisplayName("巡检只在总开关和健康开关同时开启时装配，与业务通知无关")
    void requiresBothSwitches(boolean bot, boolean health, int expected) {
        new ApplicationContextRunner().withUserConfiguration(OpsHealthAlertScheduler.class)
                .withPropertyValues("app.telegram-bot.enabled=" + bot,
                        "app.telegram-bot.health-alerts.enabled=" + health)
                .withBean(TelegramOperatorLookup.class, () -> operators)
                .withBean(BotSecurityContextRunner.class, () -> security)
                .withBean(BotAlertStateRepository.class, () -> alerts)
                .withBean(BotNotificationSender.class, () -> sender)
                .withBean(OpsHealthReader.class, () -> reader)
                .run(context -> assertThat(context.getBeansOfType(OpsHealthAlertScheduler.class)).hasSize(expected));
    }

    @Test
    @DisplayName("五项异常数分别入指纹，只将汇总、命令和运维链接私聊给实时管理员")
    void summarizesAllCounts() {
        var users = new CurrentUserResolver(new AuthenticationTrustResolverImpl());
        when(events.stats()).thenReturn(new PublicationStats(15, 1, 9, 2, 20));
        when(media.stats(null)).thenAnswer(_ -> {
            assertThat(users.resolve().hasRole(ActorRole.ADMIN)).isTrue();
            return new MediaStatsSnapshot(0, 0, 3, 0, 0, 0);
        });
        when(incentives.stats()).thenReturn(new IncentiveStatsSnapshot(
                0, BigInteger.ZERO, BigInteger.ZERO, 0, 0, 4, null));
        when(auctions.stats()).thenReturn(new AuctionStatsSnapshot(0, 0, 5, 0, 0, BigInteger.ZERO));
        when(alerts.claim(ACTIVE, Optional.empty())).thenReturn(Optional.of(CLAIM));
        when(operators.activeAdminTelegramUserIds()).thenReturn(List.of(REVIEWER, ADMIN)).thenReturn(List.of(ADMIN));
        when(operators.findActiveOperator(REVIEWER)).thenReturn(Optional.of(operator(REVIEWER)));

        scheduler.check();

        assertThat(users.resolve().isGuest()).isTrue();
        ArgumentCaptor<TelegramText> card = ArgumentCaptor.forClass(TelegramText.class);
        verify(api).sendMessage(eq(ADMIN), card.capture());
        assertThat(card.getValue().text()).contains("失败 1 条", "停滞 2 条", "失败 3 个", "未结算 4 天",
                "待交割竞拍 5 场", "/ops", "/rank", "/auctions");
        assertThat(card.getValue().replyMarkup().inlineKeyboard().getFirst())
                .extracting(InlineKeyboardButton::url)
                .containsExactly(CONSOLE + "/admin/ops/events", CONSOLE + "/admin/ops/media",
                        CONSOLE + "/admin/incentives/rankings", CONSOLE + "/admin/auctions");
        verifyNoMoreInteractions(api);
    }

    @Test
    @DisplayName("同一指纹每轮交给存储裁定，冷却期间抑制，冷却到期后再次通知")
    void followsCooldownDecisions() {
        when(events.stats()).thenReturn(new PublicationStats(1, 1, 0, 0, 2))
                .thenReturn(new PublicationStats(11, 1, 9, 0, 3));
        var alert = new BotAlert(ACTIVE.key(), "1/0/0/0/0");
        when(alerts.claim(alert, Optional.empty())).thenReturn(Optional.of(CLAIM)).thenReturn(Optional.empty())
                .thenReturn(Optional.of(CLAIM));

        scheduler.check();
        scheduler.check();
        verify(api).sendMessage(eq(ADMIN), any(TelegramText.class));

        scheduler.check();
        verify(alerts, times(3)).claim(alert, Optional.empty());
        verify(api, times(2)).sendMessage(eq(ADMIN), any(TelegramText.class));
    }

    @Test
    @DisplayName("事件异常总数不变，失败转为停滞时指纹变化并立即告警")
    void distinguishesStaleAndFailed() {
        when(events.stats()).thenReturn(new PublicationStats(1, 1, 0, 0, 0))
                .thenReturn(new PublicationStats(1, 0, 0, 1, 0));
        when(alerts.claim(any(), any())).thenReturn(Optional.of(CLAIM));

        scheduler.check();
        scheduler.check();

        ArgumentCaptor<BotAlert> claims = ArgumentCaptor.forClass(BotAlert.class);
        verify(alerts, times(2)).claim(claims.capture(), any());
        assertThat(claims.getAllValues()).extracting(BotAlert::fingerprint).containsExactly("1/0/0/0/0", "0/1/0/0/0");
        verify(api, times(2)).sendMessage(eq(ADMIN), any(TelegramText.class));
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("四类异常均清零时只确认存储中的未恢复指纹，正常业务量不会触发通知")
    void resolvesActiveFingerprint(CapturedOutput output) {
        when(alerts.snapshot(ACTIVE.key())).thenReturn(Optional.of(STATE)).thenReturn(Optional.empty());
        when(alerts.resolve(STATE)).thenReturn(true);

        scheduler.check();
        scheduler.check();

        verify(alerts).resolve(STATE);
        verify(alerts, never()).claim(any(), any());
        assertThat(output.getAll()).containsOnlyOnce("全部恢复正常");
        verifyNoInteractions(api);
    }

    @Test
    @DisplayName("数据源异常时保留已有告警，不将未完成的检查当成恢复")
    void doesNotResolveOnReadFailure() {
        when(alerts.snapshot(ACTIVE.key())).thenReturn(Optional.of(STATE));
        when(media.stats(null)).thenThrow(new IllegalStateException());

        scheduler.check();

        verify(alerts, never()).resolve(any());
        verify(alerts, never()).claim(any(), any());
        verifyNoInteractions(api);
    }

    @Test
    @DisplayName("管理员授权已撤销时不以审核员身份读取运维数据或消费通知资格")
    void ignoresRevokedAdmin() {
        when(operators.findActiveOperator(ADMIN)).thenReturn(Optional.of(operator(ADMIN)));

        scheduler.check();

        verifyNoInteractions(events, media, incentives, auctions, alerts, api);
    }
}
