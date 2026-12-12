package com.studentunion.telegrambot.handler;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.auction.api.AuctionStatsSnapshot;
import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.catalog.api.CatalogListingSnapshot;
import com.studentunion.catalog.api.CatalogReviewStatsSnapshot;
import com.studentunion.content.api.ContentStatsSnapshot;
import com.studentunion.incentive.api.RankingDaySnapshot;
import com.studentunion.report.api.ReportReviewStatsSnapshot;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.telegrambot.client.InlineKeyboardButton;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("运营工作台跨中心导航与引导输入")
class TelegramNavigationTests extends TelegramWorkspaceFixture {
    @Test
    @DisplayName("同一刷新令牌可连续使用，图文入口原地换图")
    void refreshesInPlace() {
        dashboard();
        chat.send("/start");
        String refresh = Objects.requireNonNull(chat.rows().getLast().getFirst().callbackData());
        chat.clickToken(refresh);

        assertThat(chat.clickToken(refresh)).contains("运营工作台");
        assertThat(chat.method()).isEqualTo("editMessageMedia");
        assertThat(chat.click("⚙️ 系统运维")).contains("事件健康");
        assertThat(chat.method()).isEqualTo("editMessageMedia");
        assertThat(chat.rows().getLast()).extracting(InlineKeyboardButton::text).containsExactly("← 返回首页");
    }

    @Test
    @DisplayName("最新档案和检索候选先点选再读取详情版本，编号和花名不可注入 HTML")
    void searchesListings() {
        dashboard();
        UUID id = UUID.randomUUID();
        var city = new CityCode("cd");
        var page = PageQuery.of(0, 5);
        var status = AvailabilityStatus.OPEN;
        var item = new CatalogListingBrief(id, "cd", "A12", "小<雨>", status,
                "DRAFT", "VERIFIED", 1);
        when(catalog.searchListings(null, null, page)).thenReturn(new PageResult<>(List.of(item), page, 1));
        when(catalog.searchListings(null, "小雨", page)).thenReturn(new PageResult<>(List.of(item), page, 1));
        when(catalog.listingDetail(id, city)).thenReturn(new CatalogListingSnapshot(
                id, "cd", "A12", "小<雨>", status, "DRAFT", "VERIFIED", 0, null, 3));
        chat.send("/start");
        chat.click("🏠 档案与专区");
        assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).contains("cd / A12 · 小<雨>");
        assertThat(chat.click("🔍 搜索档案")).contains("无需输入命令");
        chat.send("小雨");
        assertThat(chat.method()).isEqualTo("editMessageCaption");
        verify(catalog, never()).listingDetail(any(), any());

        assertThat(chat.click("cd / A12 · 小<雨>")).contains("<code>A12</code>", "小&lt;雨&gt;", "版本号：3");
        assertThat(chat.method()).isEqualTo("editMessageCaption");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/start", "← 返回首页"})
    @DisplayName("引导检索可由开始命令和导航中止，随后的命令不再当作关键词")
    void exitsSearch(String input) {
        dashboard();
        chat.send("/start");
        chat.click("👤 会员与积分");
        assertThat(chat.click("🔍 查找会员")).contains("用户名");
        assertThat(chat.method()).isEqualTo("editMessageCaption");

        String result = input.startsWith("/") ? chat.send(input) : chat.click(input);
        assertThat(result).contains("运营工作台");
        assertThat(chat.send("/help")).contains("命令速查");
        verify(identity, never()).searchUsers(any(), any());
    }

    @Test
    @DisplayName("首页进入审核队列，切换档案页只使用已授权城市，再原地返回首页")
    void reviewTabs() {
        dashboard();
        var cd = new CityCode("cd");
        PageQuery page = PageQuery.of(0, 5);
        when(cities.grantedCities(chat.actor())).thenReturn(Set.of(cd));
        when(reports.reviewStats(chat.actor(), cd)).thenReturn(new ReportReviewStatsSnapshot(3, 1, 0, 0));
        when(catalog.reviewStats(chat.actor(), cd)).thenReturn(new CatalogReviewStatsSnapshot(2, 0, 0));
        when(reports.pendingQueue(chat.actor(), cd, page)).thenReturn(new PageResult<>(List.of(), page, 0));
        when(catalog.reviewQueue(chat.actor(), cd, page)).thenReturn(new PageResult<>(List.of(), page, 0));

        chat.send("/start");
        chat.click("📋 审核中心 (12)");
        assertThat(chat.method()).isEqualTo("editMessageMedia");
        chat.click("待核验档案 (2)");
        assertThat(chat.rows().getFirst()).extracting(InlineKeyboardButton::text)
                .containsExactly("待审报告 (3)", "● 待核验档案 (2)");
        assertThat(chat.click("← 返回首页")).contains("运营工作台");
        assertThat(chat.method()).isEqualTo("editMessageMedia");
    }

    @Test
    @DisplayName("内容切换分类时替换媒体，纯翻页和同页刷新分别走配文和媒体接口")
    void contentPage() {
        dashboard();
        PageQuery first = PageQuery.of(0, 5);
        PageQuery second = PageQuery.of(1, 5);
        when(content.stats(null)).thenReturn(new ContentStatsSnapshot(2, 5, 0, 3, 8));
        when(content.listNotices(null, first)).thenReturn(new PageResult<>(List.of(), first, 0));
        when(content.listAnnouncements(null, first)).thenReturn(new PageResult<>(List.of(), first, 6));
        when(content.listAnnouncements(null, second)).thenReturn(new PageResult<>(List.of(), second, 6));

        chat.send("/start");
        chat.click("📢 内容运营");
        assertThat(chat.rows().getFirst()).extracting(InlineKeyboardButton::text)
                .containsExactly("● 通知条", "公告", "娱乐文章");
        chat.click("公告");
        assertThat(chat.method()).isEqualTo("editMessageMedia");
        assertThat(chat.click("下一页")).contains("第 2 页");
        assertThat(chat.method()).isEqualTo("editMessageCaption");
        chat.click("↻ 刷新");
        assertThat(chat.method()).isEqualTo("editMessageMedia");
    }

    @Test
    @DisplayName("竞拍状态筛选可直达日榜，今日无补结按钮，昨日未结算才允许补结")
    void rankingTabs() {
        dashboard();
        PageQuery page = PageQuery.of(0, 5);
        PageQuery top = PageQuery.of(0, 10);
        when(auctions.stats()).thenReturn(new AuctionStatsSnapshot(1, 0, 2, 1, 0, BigInteger.TEN));
        when(auctions.listAuctions(null, page)).thenReturn(new PageResult<>(List.of(), page, 0));
        when(auctions.listAuctions("ACTIVE", page)).thenReturn(new PageResult<>(List.of(), page, 0));
        LocalDate today = LocalDate.of(2026, 1, 2);
        for (LocalDate date : List.of(today, today.minusDays(1))) {
            when(incentives.rankingDay(date, null, top)).thenReturn(
                    new RankingDaySnapshot(date, false, null, 0, new PageResult<>(List.of(), top, 0)));
        }

        chat.send("/start");
        chat.click("🔨 竞拍与日榜");
        assertThat(chat.click("进行中")).contains("ACTIVE");
        assertThat(chat.click("发言日榜")).contains("今日实时榜");
        assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).doesNotContain("✅ 补结日榜");
        chat.click("昨日");
        assertThat(chat.buttons()).extracting(InlineKeyboardButton::text).contains("✅ 补结日榜", "● 昨日");
        assertThat(chat.method()).isEqualTo("editMessageMedia");
    }
}
