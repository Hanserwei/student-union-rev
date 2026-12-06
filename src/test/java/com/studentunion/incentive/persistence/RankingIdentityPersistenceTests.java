package com.studentunion.incentive.persistence;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.incentive.application.ranking.RankingAdminService;
import com.studentunion.incentive.application.ranking.SpeechRankingQueryService;
import com.studentunion.incentive.application.ranking.SpeechRankingService;
import com.studentunion.incentive.application.ranking.view.AdminRankingDay;
import com.studentunion.shared.domain.PageQuery;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@DirtiesContext
@Transactional
@DisplayName("日榜管理检索与会员展示的身份边界")
class RankingIdentityPersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    private static final Instant NOW = Instant.parse("2026-01-10T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 1, 10);
    @Autowired RankingAdminService admin;
    @Autowired SpeechRankingService ranking;
    @Autowired SpeechRankingQueryService queries;
    @Autowired JdbcClient jdbc;
    @Autowired JsonMapper json;
    @MockitoBean Clock clock;

    @BeforeEach
    void clock() {
        when(clock.instant()).thenReturn(NOW);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
    }

    @Test
    @DisplayName("会员端序列化的排行榜仅展示 Unicode 首字和星号且没有账号名字段")
    void publicLeaderboardOmitsUsername() {
        UUID speaker = member();
        ranking.syncHourly(TODAY, speaker, 2, NOW);

        JsonNode row = json.valueToTree(queries.leaderboard(speaker)).required("entries").required(0);

        assertThat(row.required("displayName").asString()).isEqualTo("🌲***");
        assertThat(row.has("username")).isFalse();
        assertThat(row.has("userId")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("实时和终榜按昵称过滤后都保留完整榜单名次、真实账号名和全日人数")
    void filtersAdminRankByNickname(boolean settle) {
        LocalDate date = TODAY.minusDays(1);
        UUID first = member();
        UUID second = member();
        jdbc.sql("UPDATE user_account SET display_name='杉树读者' WHERE id=?").param(second).update();
        ranking.syncHourly(date, first, 12, NOW);
        ranking.syncHourly(date, second, 8, NOW);
        if (settle) {
            ranking.settleDailyRanking(date);
            jdbc.sql("UPDATE user_account SET status='SUSPENDED' WHERE id=?").param(second).update();
        }

        AdminRankingDay day = admin.day(date, "树读", PageQuery.of(0, 1));

        assertThat(day.participantCount()).isEqualTo(2);
        assertThat(day.rankings().totalElements()).isOne();
        assertThat(day.rankings().items()).singleElement().satisfies(row -> {
            assertThat(row.userId()).isEqualTo(second);
            assertThat(row.rankPosition()).isEqualTo(2);
            assertThat(row.username()).isEqualTo(second.toString().replace("-", ""));
        });
    }

    @Test
    @DisplayName("工作台按用户名片段查询时对大小写不敏感")
    void filtersAdminRankByUsername() {
        UUID speaker = member();
        ranking.syncHourly(TODAY, speaker, 3, NOW);
        String query = speaker.toString().substring(0, 8).toUpperCase(Locale.ROOT);

        AdminRankingDay day = admin.day(TODAY, query, PageQuery.of(0));

        assertThat(day.rankings().items()).singleElement().satisfies(row -> assertThat(row.userId()).isEqualTo(speaker));
    }

    private UUID member() {
        UUID id = UUID.randomUUID();
        String username = id.toString().replace("-", "");
        jdbc.sql("INSERT INTO user_account(id,username,display_name,invite_code,status) VALUES (?,?,'🌲会员',?,'ACTIVE')")
                .params(id, username, username.toUpperCase(Locale.ROOT)).update();
        jdbc.sql("""
                INSERT INTO external_identity(id,user_id,provider,external_user_id,external_display_name,verified_at)
                VALUES (gen_random_uuid(),?,'TELEGRAM',?,'外部昵称',now())
                """).params(id, Long.toString(1 + (id.getMostSignificantBits() & Long.MAX_VALUE) / 2)).update();
        return id;
    }
}
