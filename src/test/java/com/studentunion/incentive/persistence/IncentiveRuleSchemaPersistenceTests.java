package com.studentunion.incentive.persistence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@Transactional
@Sql("/incentive/rule-constraints.sql")
@ActiveProfiles({"dev", "test"})
@DisplayName("PostgreSQL 激励规则、进度与排行榜约束")
class IncentiveRuleSchemaPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired JdbcClient jdbc;

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE badge_definition SET tier_level=5 WHERE tier_level=4",
            "UPDATE badge_definition SET required_reputation=-1 WHERE tier_level=1",
            "UPDATE incentive_activity SET ends_at=starts_at",
            "UPDATE incentive_activity SET publish_status='UNKNOWN'",
            "UPDATE incentive_task SET target_value=0",
            "UPDATE incentive_task SET reward_points=-1",
            "UPDATE incentive_task SET reward_reputation=-1",
            "UPDATE user_task_progress SET current_value=-1",
            "UPDATE user_task_progress SET status='UNKNOWN'",
            "UPDATE user_task_progress SET status='CLAIMED'",
            "UPDATE user_task_progress SET claimed_at=now()",
            "UPDATE speech_daily_stat SET message_count=-1",
            "UPDATE speech_daily_ranking SET rank_position=0 WHERE rank_position=1",
            "UPDATE speech_daily_ranking SET message_count=-1",
            "UPDATE speech_daily_ranking SET reward_points=-1",
            "UPDATE speech_daily_ranking SET settlement_status='UNKNOWN'",
            "UPDATE speech_daily_ranking SET settled_at=NULL",
            "UPDATE speech_daily_ranking SET settlement_status='UNSETTLED'"
    })
    @DisplayName("数据库拒绝越界阈值、负数、无效状态或与状态冲突的时间")
    void enforcesRuleChecks(String invalidMutation) {
        assertThatThrownBy(() -> jdbc.sql(invalidMutation).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE badge_definition SET tier_level=2 WHERE tier_level=1",
            "UPDATE badge_definition SET required_reputation=5 WHERE tier_level=1",
            "UPDATE incentive_task SET code='SECOND' WHERE code='FIRST'",
            "UPDATE speech_daily_ranking SET rank_position=1 WHERE rank_position=2"
    })
    @DisplayName("徽章档位及信誉阈值、任务编码、同日名次均不能重复")
    void enforcesUniqueRuleKeys(String duplicate) {
        assertThatThrownBy(() -> jdbc.sql(duplicate).update()).isInstanceOf(DuplicateKeyException.class);
    }
}
