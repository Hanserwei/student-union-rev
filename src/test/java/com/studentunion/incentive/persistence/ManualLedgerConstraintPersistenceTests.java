package com.studentunion.incentive.persistence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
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
@ActiveProfiles({"dev", "test"})
@Transactional
@Sql("/incentive/manual-ledger.sql")
@DisplayName("人工分录方向、余额底线与只追加约束")
class ManualLedgerConstraintPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired JdbcClient jdbc;

    @ParameterizedTest
    @ValueSource(strings = {
            "UPDATE points_ledger SET description='覆盖' WHERE idempotency_key='manual-adj:test-points'",
            "DELETE FROM points_ledger WHERE idempotency_key='manual-adj:test-points'",
            "UPDATE reputation_event SET description='覆盖' WHERE idempotency_key='manual-adj:test-rep'",
            "DELETE FROM reputation_event WHERE idempotency_key='manual-adj:test-rep'"
    })
    @DisplayName("数据库拒绝修改或删除两本账中已追加的负向分录")
    void rejectsMutation(String statement) {
        assertThatThrownBy(() -> jdbc.sql(statement).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @CsvSource({"MANUAL_DEBIT,1,0,0", "MANUAL_DEBIT,0,0,0", "MANUAL_CREDIT,-1,0,0",
            "MANUAL_CREDIT,0,0,0", "MANUAL_DEBIT,-1,1,0", "MANUAL_CREDIT,1,-1,0", "MANUAL_DEBIT,-1,0,-1"})
    @DisplayName("人工积分方向须正确、冻结差额须为零、变动后余额须非负")
    void enforcesPointsChecks(String type, long available, long frozen, long after) {
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO points_ledger(id,user_id,entry_type,available_delta,frozen_delta,available_balance_after,
                    frozen_balance_after,idempotency_key,reference_type,reference_id,description,occurred_at)
                SELECT gen_random_uuid(),user_id,?,?,?,?,0,'manual-adj:invalid','INCENTIVE_ACCOUNT',user_id,'核对',now()
                FROM incentive_account WHERE user_id='a5ac0000-0000-0000-0000-000000000001'
                """).params(type, available, frozen, after).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @CsvSource({"MANUAL_DEBIT,0,0", "MANUAL_DEBIT,1,0", "MANUAL_CREDIT,-1,0",
            "MANUAL_CREDIT,0,0", "REPORT_EVIDENCE_VERIFIED,-1,0", "MANUAL_DEBIT,-1,-1"})
    @DisplayName("信誉只有人工借记允许负差额，任何入账后余额均不得为负")
    void enforcesReputationChecks(String type, long delta, long after) {
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO reputation_event(id,user_id,event_type,delta,balance_after,idempotency_key,
                    reference_type,reference_id,description,occurred_at)
                SELECT gen_random_uuid(),user_id,?,?,?,'manual-adj:invalid','INCENTIVE_ACCOUNT',user_id,'核对',now()
                FROM incentive_account WHERE user_id='a5ac0000-0000-0000-0000-000000000001'
                """).params(type, delta, after).update()).isInstanceOf(DataIntegrityViolationException.class);
    }
}
