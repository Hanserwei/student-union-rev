package com.studentunion.telegrambot.handler.common;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.auction.api.AuctionStatsSnapshot;
import com.studentunion.catalog.api.CatalogAdminStatsSnapshot;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.catalog.api.CatalogReviewStatsSnapshot;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.content.api.ContentStatsSnapshot;
import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityStatsSnapshot;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.api.IncentiveStatsSnapshot;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.media.api.MediaStatsSnapshot;
import com.studentunion.region.CitySummary;
import com.studentunion.region.api.RegionOpsPort;
import com.studentunion.region.api.RegionStatsSnapshot;
import com.studentunion.report.api.ReportAdminStatsSnapshot;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.report.api.ReportReviewStatsSnapshot;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.shared.system.PublicationStats;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.handler.catalog.CatalogMenu;

import static com.studentunion.telegrambot.handler.common.BotCommandChat.ADMIN;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.REVIEWER;
import static com.studentunion.telegrambot.handler.common.BotCommandChat.command;
import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("通用私聊指令")
class CommonCommandHandlerTests {
    private static final CityCode CD = new CityCode("cd");
    private static final CityCode CQ = new CityCode("cq");
    private static final CitySummary CHENGDU = new CitySummary("cd", "成都", "cd.example.org",
            "https://help.example.org");
    private static final CitySummary CHONGQING = new CitySummary("cq", "重庆", "cq.example.org", null);

    private final BotCommandChat chat = new BotCommandChat();
    private final RegionOpsPort regions = mock();
    private final CatalogOpsPort catalog = mock();
    private final ReportOpsPort reports = mock();
    private final ContentOpsPort content = mock();
    private final MediaOpsPort media = mock();
    private final IdentityOpsPort identities = mock();
    private final IncentiveOpsPort incentives = mock();
    private final AuctionOpsPort auctions = mock();
    private final ModulithEventOpsService events = mock();
    private final CityStatsQueryService cities = new CityStatsQueryService(regions, catalog, reports, content, media);
    private final SiteStatsQueryService site = new SiteStatsQueryService(regions, identities, incentives, auctions,
            events);
    private final CommonCommandHandler handler = handlerWithConsole("https://console.example.org/ops");

    @Nested
    @DisplayName("按角色生成菜单和身份卡")
    class Menus {
        @Test
        @DisplayName("只注册四个通用指令，由分发器保留取消指令")
        void exposesRoutes() {
            assertThat(handler.commands()).containsExactlyInAnyOrder("start", "help", "whoami", "stats");
        }

        @ParameterizedTest
        @ValueSource(strings = {"start", "help"})
        @DisplayName("管理员菜单含车库用法和可路由至专区首页的按钮")
        void adminMenu(String name) {
            handler.handleCommand(command(ADMIN, name));

            assertThat(chat.last().text()).contains("/stats", "/whoami", "/cancel", "/listing", "/avail",
                    "/collections");
            assertThat(chat.action("浏览专区")).isEqualTo(CatalogMenu.collections());
            assertThat(handler.callbackActions()).contains(chat.action("运营统计").actionType());
            verify(chat.callbacks()).issue(ADMIN, CatalogMenu.collections());
        }

        @ParameterizedTest
        @ValueSource(strings = {"start", "help"})
        @DisplayName("审核员只获得身份和待审入口，不签发管理按钮")
        void reviewerMenu(String name) {
            handler.handleCommand(command(REVIEWER, name));

            assertThat(chat.last().text()).contains("/stats", "/whoami", "/cancel", "授权城市")
                    .contains("/review", "/report ", "/listing_review")
                    .doesNotContain("/listing ", "/avail", "/collections");
            assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).containsExactly("我的身份", "待审统计", "审核工作台",
                    "报告摘要", "档案核验摘要");
            assertThat(handler.callbackActions()).containsExactlyInAnyOrder(
                    chat.action("我的身份").actionType(), chat.action("待审统计").actionType(),
                    chat.action("审核工作台").actionType());
        }

        @Test
        @DisplayName("身份按钮使用点击者站内资料和当前分城，排除外部用户名、站点和联系地址")
        void showsCurrentIdentity() {
            handler.handleCommand(command(ADMIN, "start"));
            when(regions.reviewCities(REVIEWER.actor())).thenReturn(List.of(CHENGDU, CHONGQING));

            handler.handleCallback(chat.click(REVIEWER, "我的身份"));

            assertThat(chat.last().text()).contains(REVIEWER.username(), REVIEWER.displayName(), "MEMBER", "REVIEWER",
                    "成都（cd）", "重庆（cq）").doesNotContain("ADMIN", "external_name", "example.org");
        }

        @Test
        @DisplayName("授权城市超过单条消息长度时仍能看到末尾城市")
        void splitsLongDirectory() {
            List<CitySummary> directory = IntStream.range(0, 600)
                    .mapToObj(i -> new CitySummary("s" + i, "城市" + i, "example.org", null)).toList();
            when(regions.reviewCities(ADMIN.actor())).thenReturn(directory);

            handler.handleCommand(command(ADMIN, "whoami"));

            verify(chat.api(), atLeast(2)).sendMessage(eq(ADMIN.telegramUserId()), anyString());
            assertThat(chat.last().text()).hasSizeLessThanOrEqualTo(4096).contains("城市599（s599）");
        }
    }

    @Nested
    @DisplayName("审核员待审统计")
    class ReviewerStats {
        @Test
        @DisplayName("旧管理菜单点击时已降级，仅汇总授权城市的待审数")
        void sumsCurrentGrants() {
            handler.handleCommand(command(ADMIN, "start"));
            when(regions.reviewCities(REVIEWER.actor())).thenReturn(List.of(CHENGDU, CHONGQING));
            pending(CD, 2, 5);
            pending(CQ, 7, 3);

            handler.handleCallback(chat.click(REVIEWER, "运营统计"));

            assertThat(chat.last().text()).contains("待审档案 9，待审报告 8", "成都（cd）", "重庆（cq）")
                    .doesNotContain("999", "会员", "全站");
            assertThat(chat.buttons()).isEmpty();
            verify(regions, never()).stats();
            verify(catalog, never()).adminStats(any());
            verify(reports, never()).adminStats(any());
            verifyNoInteractions(identities, events, incentives, auctions, content, media);
        }

        @Test
        @DisplayName("指定已授权城市时不查询其他授权城市")
        void selectsOneCity() {
            when(regions.reviewCities(REVIEWER.actor())).thenReturn(List.of(CHENGDU, CHONGQING));
            pending(CQ, 11, 13);

            handler.handleCommand(command(REVIEWER, "stats cq"));

            assertThat(chat.last().text()).contains("重庆（cq）", "待审档案 11，待审报告 13").doesNotContain("成都");
            verify(catalog, never()).reviewStats(REVIEWER.actor(), CD);
            verify(reports, never()).reviewStats(REVIEWER.actor(), CD);
        }

        @Test
        @DisplayName("拒绝未授权城市且不查询任何统计")
        void deniesUnassignedCity() {
            when(regions.reviewCities(REVIEWER.actor())).thenReturn(List.of(CHENGDU));

            handler.handleCommand(command(REVIEWER, "stats cq"));

            assertThat(chat.last().text()).contains("无权限");
            verifyNoInteractions(catalog, reports, content, media, identities, incentives, auctions, events);
        }

        @Test
        @DisplayName("没有授权城市时不回退到全站")
        void emptyGrants() {
            when(regions.reviewCities(REVIEWER.actor())).thenReturn(List.of());

            handler.handleCommand(command(REVIEWER, "stats"));

            assertThat(chat.last().text()).contains("暂无授权");
            verifyNoInteractions(catalog, reports, content, media, identities, incentives, auctions, events);
        }

        private void pending(CityCode code, long listings, long pendingReports) {
            when(catalog.reviewStats(REVIEWER.actor(), code))
                    .thenReturn(new CatalogReviewStatsSnapshot(listings, 999, 999));
            when(reports.reviewStats(REVIEWER.actor(), code))
                    .thenReturn(new ReportReviewStatsSnapshot(pendingReports, 999, 999, 999));
        }
    }

    @Nested
    @DisplayName("管理员运营统计")
    class AdminStats {
        @ParameterizedTest
        @ValueSource(strings = {"stats", "stats cd"})
        @DisplayName("城市筛选只作用于四个支持分城的端口，全站指标和管理台链接仍可用")
        void showsDashboard(String line) {
            CityCode filter = line.equals("stats") ? null : CD;
            when(catalog.adminStats(filter)).thenReturn(new CatalogAdminStatsSnapshot(100, 70, 20, 10, 10, 3, 50, 5));
            when(reports.adminStats(filter)).thenReturn(new ReportAdminStatsSnapshot(19, 5, 50, 6, 7, 8));
            when(content.stats(filter)).thenReturn(new ContentStatsSnapshot(12, 34, 3, 4, 5));
            when(media.stats(filter)).thenReturn(new MediaStatsSnapshot(2, 3, 17, 9, 4, 2));
            when(regions.stats()).thenReturn(new RegionStatsSnapshot(32, 16, 60, 45));
            when(identities.stats()).thenReturn(new IdentityStatsSnapshot(888, 700, 188, 86, 10, 2, 11, 13, 15));
            when(incentives.stats()).thenReturn(new IncentiveStatsSnapshot(
                    77, BigInteger.TEN.pow(22), BigInteger.ONE, 3, 5, 8, null));
            when(auctions.stats()).thenReturn(new AuctionStatsSnapshot(1, 2, 20, 50, 6, BigInteger.TEN));
            when(events.stats()).thenReturn(new PublicationStats(21, 4, 5, 8, 98));

            handler.handleCommand(command(ADMIN, line));

            assertThat(chat.last().text()).contains(filter == null ? "运营统计 · 全站" : "运营统计 · cd", "全站概况",
                    "档案 · 共 100", "报告 · 待审 19", "内容 · 生效通知 12", "私有凭证运维", "失败 17",
                    "地区 · 启用城市 16/32", "会员 · 共 888", "激励", BigInteger.TEN.pow(22).toString(),
                    "竞拍", "待交割 20", "Modulith 事件 · 未完成 21", "积压 8");
            assertThat(chat.button("打开管理台").url()).isEqualTo("https://console.example.org/ops/admin/dashboard");
            verify(regions, never()).reviewCities(any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"stats cd cq", "stats ../", "stats abcd1234567890123"})
        @DisplayName("非法城市条件不能被当成全站查询")
        void rejectsInvalidScope(String line) {
            handler.handleCommand(command(ADMIN, line));

            assertThat(chat.last().text()).contains("/stats");
            verifyNoInteractions(regions, catalog, reports, content, media, identities, incentives, auctions, events);
        }
    }

    private CommonCommandHandler handlerWithConsole(String url) {
        var links = new ConsoleLinkBuilder(properties(Map.of("app.telegram-bot.console-base-url", url)));
        return new CommonCommandHandler(chat.api(), chat.callbacks(), links, cities, site, List.of());
    }
}
