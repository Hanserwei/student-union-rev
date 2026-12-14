package com.studentunion.incentive.persistence;

import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@DisplayName("V20 老库经 V25 升级到当前基线，保留原始审核、发言和任务状态")
class SpeechOwnershipMigrationPersistenceTests {
    private static final UUID CURRENT = UUID.randomUUID();

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    /** 先建老库并写入当时合法的历史，再由真实 Flyway 依次向前迁移。 */
    @BeforeAll
    static void migrate() {
        var database = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(),
                postgres.getPassword());
        Flyway.configure().dataSource(database).target("20").load().migrate();
        new ResourceDatabasePopulator(new ClassPathResource("catalog/discovery.sql"),
                new ClassPathResource("report/workbench.sql")).execute(database);
        JdbcClient jdbc = JdbcClient.create(database);
        jdbc.sql("UPDATE listing SET version = 7 WHERE display_code = 'A1'").update();
        jdbc.sql("UPDATE report SET version = 11 WHERE review_status = 'APPROVED'").update();
        jdbc.sql("""
                INSERT INTO admin_data_transfer_job
                    (id, direction, dataset, format, params_json, created_by, trace_id, created_at)
                VALUES (gen_random_uuid(), 'IMPORT', 'speech-samples', 'CSV', '{}', gen_random_uuid(), 'old', now())
                """).update();
        jdbc.sql("""
                INSERT INTO event_publication (id, listener_id, event_type, serialized_event, publication_date, status)
                VALUES (gen_random_uuid(), 'old', 'legacy', '{}', now(), 'PUBLISHED')
                """).update();
        Flyway.configure().dataSource(database).target("25").load().migrate();
        seedDuplicates(jdbc);
        seedLegacyTasks(jdbc);
        Flyway.configure().dataSource(database).load().migrate();
    }

    @Test
    @DisplayName("未结日保留正确归属和人工采样，并拒绝同一来源再写另一人")
    void openDay() {
        JdbcClient jdbc = client();
        assertThat(jdbc.sql("""
                SELECT user_id FROM speech_daily_stat WHERE stat_date = DATE '2020-01-02' AND counter_source = 42
                """).query(UUID.class).list()).containsExactly(CURRENT);
        assertThat(jdbc.sql("SELECT message_count FROM speech_daily_stat WHERE counter_source IS NULL")
                .query(Integer.class).single()).isEqualTo(17);
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO speech_daily_stat (stat_date, user_id, message_count, synced_at, counter_source)
                VALUES ('2020-01-02', gen_random_uuid(), 3, now(), 42)
                """).update()).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("已结日保留重复来源的原始计数和冻结名次，升级不重算历史")
    void closedDay() {
        JdbcClient jdbc = client();
        List<Integer> counts = jdbc.sql("""
                SELECT message_count FROM speech_daily_stat WHERE stat_date = DATE '2020-01-01' AND counter_source = 42
                ORDER BY message_count
                """).query(Integer.class).list();

        assertThat(counts).containsExactly(10, 11);
        assertThat(jdbc.sql("SELECT message_count FROM speech_daily_ranking ORDER BY rank_position")
                .query(Integer.class).list()).containsExactly(11, 10);
    }

    @Test
    @DisplayName("旧库的审核状态、业务版本、待导入文件和事件发布记录仍可查询")
    void preservesPreviousState() {
        JdbcClient jdbc = client();
        assertThat(jdbc.sql("""
                SELECT count(*) FROM listing
                WHERE display_code = 'A1' AND compliance_status = 'VERIFIED' AND version = 7
                """).query(Integer.class).single()).isEqualTo(2);
        assertThat(jdbc.sql("""
                SELECT count(*) FROM report WHERE review_status = 'APPROVED' AND version = 11 AND age_bracket = '25-34'
                """).query(Integer.class).single()).isEqualTo(2);
        assertThat(jdbc.sql("SELECT status FROM admin_data_transfer_job WHERE trace_id = 'old'")
                .query(String.class).single()).isEqualTo("PENDING");
        assertThat(jdbc.sql("SELECT status FROM event_publication WHERE listener_id = 'old'")
                .query(String.class).single()).isEqualTo("PUBLISHED");
    }

    @Test
    @DisplayName("已有上架任务保留尝试次数与待发状态，旧暂存记录仍按原到期时间进入清理队列")
    void migratesPendingWork() {
        JdbcClient jdbc = client();
        assertThat(jdbc.sql("""
                SELECT attempts FROM telegram_bot_delivery
                WHERE status = 'READY' AND auction_id IS NULL AND claim_id IS NULL
                """).query(Integer.class).list()).containsExactly(3);
        assertThat(jdbc.sql("""
                SELECT cleanup_failures FROM catalog_staged_member_media
                WHERE next_cleanup_at IS NULL AND expires_at < now()
                """).query(Integer.class).list()).containsExactly(0);
    }

    private static void seedLegacyTasks(JdbcClient jdbc) {
        UUID event = UUID.randomUUID();
        String type = "com.studentunion.auction.AuctionActivatedEvent";
        jdbc.sql("INSERT INTO telegram_bot_notified_event (event_type, event_id) VALUES (?, ?)")
                .params(type, event).update();
        jdbc.sql("""
                INSERT INTO telegram_bot_delivery (id, bot_key, event_type, event_id, chat_id, card, due_at, attempts)
                VALUES (gen_random_uuid(), 'default', ?, ?, -505, '{"text":"旧上架卡"}', now(), 3)
                """).params(type, event).update();
        jdbc.sql("""
                INSERT INTO catalog_staged_member_media (id, created_by, media_type, sha256, expires_at)
                VALUES (gen_random_uuid(), gen_random_uuid(), 'IMAGE', repeat('a', 64), now() - interval '1 hour')
                """).update();
    }

    private static JdbcClient client() {
        return JdbcClient.create(new DriverManagerDataSource(postgres.getJdbcUrl(),
                postgres.getUsername(), postgres.getPassword()));
    }

    private static void seedDuplicates(JdbcClient jdbc) {
        jdbc.sql("""
                INSERT INTO user_account (id, username, display_name, invite_code, status)
                VALUES (?, 'current', '当前会员', 'CURRENT', 'ACTIVE')
                """).param(CURRENT).update();
        jdbc.sql("""
                INSERT INTO external_identity
                    (id, user_id, provider, external_user_id, external_display_name, verified_at)
                VALUES (gen_random_uuid(), ?, 'TELEGRAM', '42', '会员', now())
                """).param(CURRENT).update();
        jdbc.sql("""
                INSERT INTO speech_daily_stat (stat_date, user_id, message_count, synced_at, counter_source)
                VALUES ('2020-01-01', gen_random_uuid(), 10, now(), 42), ('2020-01-01', ?, 11, now(), 42),
                       ('2020-01-02', gen_random_uuid(), 10, now(), 42), ('2020-01-02', ?, 11, now(), 42),
                       ('2020-01-02', gen_random_uuid(), 17, now(), NULL)
                """).params(CURRENT, CURRENT).update();
        jdbc.sql("""
                INSERT INTO speech_daily_ranking
                    (stat_date, user_id, rank_position, message_count, reward_points, settlement_status, settled_at)
                SELECT stat_date, user_id, row_number() OVER (ORDER BY message_count DESC),
                       message_count, 20, 'SETTLED', now()
                FROM speech_daily_stat WHERE stat_date = DATE '2020-01-01'
                """).update();
        jdbc.sql("INSERT INTO speech_settlement_day (stat_date, settled_at) VALUES ('2020-01-01', now())").update();
    }
}
