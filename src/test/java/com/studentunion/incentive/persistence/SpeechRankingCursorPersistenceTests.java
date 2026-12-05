package com.studentunion.incentive.persistence;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.incentive.application.ranking.view.LeaderboardEntry;
import com.studentunion.incentive.application.ranking.view.LeaderboardView;
import com.studentunion.incentive.application.ranking.SpeechRankingQueryService;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("实时榜单跨页排序与资格过滤")
class SpeechRankingCursorPersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    private static final LocalDate TODAY = LocalDate.of(2026, 2, 3);
    @Autowired JdbcClient jdbc;
    @Autowired SpeechRankingQueryService rankings;

    @TestBean Clock clock;

    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-02-03T12:00:00Z"), ZoneOffset.UTC);
    }

    @Test
    @DisplayName("不同批次之间跨越同分 UUID 和较低分组，名次连续并剔除未绑定会员")
    void ranksAcrossTieAndScoreBoundaries() {
        // 第一批以第 500 个 UUID 结束。501、502 仍在同分组，503 分值较小，分列两段索引范围。
        jdbc.sql("""
                INSERT INTO user_account(id, username, display_name, invite_code, status)
                SELECT lpad(to_hex(i), 32, '0')::uuid, 'member' || i, '会员' || i, 'R' || i, 'ACTIVE'
                FROM generate_series(1,503) AS members(i)
                """).update();
        jdbc.sql("""
                INSERT INTO external_identity(id, user_id, provider, external_user_id, external_display_name, verified_at)
                SELECT gen_random_uuid(), lpad(to_hex(i), 32, '0')::uuid, 'TELEGRAM', i::text, '昵称', now()
                FROM generate_series(1,503) AS members(i) WHERE i IN (1, 501, 502, 503)
                """).update();
        jdbc.sql("""
                INSERT INTO speech_daily_stat(stat_date, user_id, message_count, synced_at)
                SELECT ?, lpad(to_hex(i), 32, '0')::uuid, CASE WHEN i <= 502 THEN 10 ELSE 8 END, now()
                FROM generate_series(1,503) AS members(i)
                """).param(TODAY).update();

        UUID owner = new UUID(0, 503);
        LeaderboardView leaderboard = rankings.leaderboard(owner);

        assertThat(leaderboard.entries()).extracting(LeaderboardEntry::rankPosition).containsExactly(1, 2, 3, 4);
        assertThat(leaderboard.entries()).extracting(LeaderboardEntry::messageCount).containsExactly(10, 10, 10, 8);
        assertThat(leaderboard.myRankPosition()).isEqualTo(4);
        assertThat(rankings.weekly(owner).getFirst().rankPosition()).isEqualTo(4);
    }
}
