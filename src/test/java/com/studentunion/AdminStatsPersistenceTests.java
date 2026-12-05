package com.studentunion;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static com.studentunion.shared.domain.ActorRole.ADMIN;
import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@DisplayName("六个管理工作台在真实 PostgreSQL 上的统计口径")
class AdminStatsPersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @TestBean Clock clock;
    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-03-04T00:00:00Z"), ZoneOffset.UTC);
    }

    @Test
    @Sql("/catalog/discovery.sql")
    @DisplayName("站点与行政区各自统计启用状态")
    void regions() throws Exception {
        jdbc.sql("UPDATE district SET enabled=false WHERE code='jj'").update();

        expectStats("regions/stats", """
                {"totalCities":3,"enabledCities":2,"totalDistricts":3,"enabledDistricts":2}
                """);
    }

    @Test
    @Sql("/catalog/discovery.sql")
    @DisplayName("运营范围内的草稿、撤销和营业状态分别计数，城市显式指定")
    void listings() throws Exception {
        expectStats("listings/stats?cityCode=cd", """
                {"totalListings":8,"publishedListings":5,"draftListings":1,"unpublishedListings":2,
                 "pendingComplianceListings":1,"revokedListings":1,"openAvailabilityListings":7,"publishedCollections":1}
                """);
    }

    @Test
    @Sql("/catalog/discovery.sql")
    @DisplayName("合法城市编码没有匹配档案时沿用管理列表的空结果语义")
    void unknownListingCity() throws Exception {
        expectStats("listings/stats?cityCode=unknown", """
                {"totalListings":0,"publishedListings":0,"draftListings":0,"unpublishedListings":0,
                 "pendingComplianceListings":0,"revokedListings":0,"openAvailabilityListings":0,"publishedCollections":0}
                """);
    }

    @Test
    @Sql({"/catalog/discovery.sql", "/dashboard/content.sql"})
    @DisplayName("分城内容统计包含全站有效通知与 FAQ，公告和娱乐按归属城市")
    void contentInCity() throws Exception {
        expectStats("content/stats?cityCode=cd", """
                {"activeNotices":2,"publishedAnnouncements":1,"draftAnnouncements":1,
                 "publishedFaqs":2,"publishedEntertainments":1}
                """);
    }

    @Test
    @Sql({"/catalog/discovery.sql", "/dashboard/content.sql"})
    @DisplayName("省略城市时包含全站稿件和全部城市，忽略浏览端的城市头")
    void allContent() throws Exception {
        expectStats("content/stats", """
                {"activeNotices":3,"publishedAnnouncements":3,"draftAnnouncements":1,
                 "publishedFaqs":3,"publishedEntertainments":2}
                """);
    }

    @Test
    @Sql("/dashboard/users.sql")
    @DisplayName("多角色和邀请关系不会重复计算账号数量，新增会员按过去 24 小时计")
    void users() throws Exception {
        expectStats("users/stats", """
                {"totalUsers":3,"activeUsers":2,"suspendedUsers":1,"telegramBoundUsers":1,
                 "reviewerCount":2,"adminCount":1,"newUsersLast24h":2,"qualifiedReferrals":1,"pendingReferrals":1}
                """);
    }

    @Test
    @Sql("/dashboard/incentives.sql")
    @DisplayName("活动窗口、账户余额与已结束的未结算 UTC 发言日按实际数据汇总")
    void incentives() throws Exception {
        expectStats("incentives/stats", """
                {"totalAccounts":2,"totalAvailablePoints":130,"totalFrozenPoints":30,"activeActivities":1,
                 "enabledTasks":1,"unsettledSpeechDays":2,"latestSettledSpeechDate":"2026-03-02"}
                """);
    }

    @Test
    @DisplayName("空账本总额为零，从未结算时没有最近结算日期")
    void emptyIncentives() throws Exception {
        expectStats("incentives/stats", """
                {"totalAccounts":0,"totalAvailablePoints":0,"totalFrozenPoints":0,"activeActivities":0,
                 "enabledTasks":0,"unsettledSpeechDays":0,"latestSettledSpeechDate":null}
                """);
    }

    @Test
    @DisplayName("多个合法账户的积分合计可超过单个账户的 bigint 上限")
    void largeIncentiveTotals() throws Exception {
        jdbc.sql("""
                INSERT INTO incentive_account(user_id, available_points)
                VALUES (gen_random_uuid(), 9223372036854775807), (gen_random_uuid(), 1)
                """).update();

        expectStats("incentives/stats", """
                {"totalAccounts":2,"totalAvailablePoints":9223372036854775808,"totalFrozenPoints":0,"activeActivities":0,
                 "enabledTasks":0,"unsettledSpeechDays":0,"latestSettledSpeechDate":null}
                """);
    }

    @Test
    @Sql({"/dashboard/users.sql", "/dashboard/auctions.sql"})
    @DisplayName("截止瞬间的 ACTIVE 场次转入待交割计数，持仓只累计仍冻结的积分")
    void auctions() throws Exception {
        expectStats("auctions/stats", """
                {"scheduledCount":1,"activeOpenCount":1,"duePendingSettlementCount":1,"settledCount":1,
                 "cancelledCount":1,"totalHeldPoints":600}
                """);
    }

    private void expectStats(String path, String expectedJson) throws Exception {
        mvc.perform(get("/api/v1/admin/" + path).with(user("operator").roles(ADMIN.roleName()))
                        .header(CITY_HEADER, "cq"))
                .andExpect(status().isOk())
                .andExpect(content().json(expectedJson, JsonCompareMode.STRICT));
    }
}
