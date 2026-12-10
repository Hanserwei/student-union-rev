package com.studentunion.shared.audit;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@DirtiesContext
@DisplayName("后台审计与业务事务共同提交且历史不可覆盖")
class AdminAuditPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    private static final CurrentUser ACTOR = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    @Autowired
    AdminAuditRecorder recorder;
    @Autowired
    AdminAuditQueryService reads;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    TransactionTemplate transactions;

    @ParameterizedTest
    @ValueSource(strings = {"UPDATE admin_audit_log SET reason='changed' WHERE target_id=?",
            "DELETE FROM admin_audit_log WHERE target_id=?"})
    @DisplayName("更新及删除既有记录均触发 PostgreSQL 23514")
    void refusesMutation(String mutation) {
        String target = UUID.randomUUID().toString();
        transactions.executeWithoutResult(tx -> append(target));
        assertThatThrownBy(() -> jdbc.sql(mutation).param(target).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .isInstanceOfSatisfying(SQLException.class, sql -> assertThat(sql.getSQLState()).isEqualTo("23514"));
        assertThat(count(target)).isOne();
    }

    @Test
    @DisplayName("业务事务回滚时不留下虚假的成功记录")
    void rollback() {
        String target = UUID.randomUUID().toString();
        transactions.executeWithoutResult(tx -> {
            append(target);
            tx.setRollbackOnly();
        });
        assertThat(count(target)).isZero();
    }

    @Test
    @DisplayName("组合检索精确匹配操作者、目标、城市和半开时间窗")
    void exactFilters() {
        String target = UUID.randomUUID().toString();
        transactions.executeWithoutResult(tx -> append(target));
        Instant at = jdbc.sql("SELECT occurred_at FROM admin_audit_log WHERE target_id=?").param(target)
                .query(java.sql.Timestamp.class).single().toInstant();

        assertThat(reads.search(filter(target, at, at.plusSeconds(1)), PageQuery.of(0)).items()).singleElement()
                .satisfies(row -> {
                    assertThat(row.actorRoles()).containsExactly("ADMIN");
                    assertThat(row.detailJson().get("enabled").asBoolean()).isTrue();
                    assertThat(row.reason()).isEqualTo("恢复");
                });
        assertThat(reads.search(filter(target, at.minusSeconds(1), at), PageQuery.of(0)).items()).isEmpty();
    }

    @Test
    @DisplayName("可持久化详情只接纳已知字段与对应的类型")
    void rejectsFreeFormDetail() {
        assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> recorder.record(ACTOR,
                AuditSamples.ENTRY_UPDATED, "test", null, null, Map.of("mediaId", "/private/example"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("全站三类筛选项分别排序去重，包含同一事务新记录")
    void facetsReflectDistinctValues() {
        transactions.executeWithoutResult(tx -> {
            append("city-1");
            append("city-2");
            recorder.record(ACTOR, AuditSamples.ITEM_DELETED, "item-1", null, "撤场", Map.of());

            assertThat(reads.facets()).isEqualTo(new AdminAuditFacets(
                    List.of(AuditSamples.ENTRY_UPDATED.target().module(), AuditSamples.ITEM_DELETED.target().module()),
                    List.of(AuditSamples.ENTRY_UPDATED.code(), AuditSamples.ITEM_DELETED.code()),
                    List.of(AuditSamples.ENTRY_UPDATED.target().type(), AuditSamples.ITEM_DELETED.target().type())));
            tx.setRollbackOnly();
        });
    }

    private static AdminAuditFilter filter(String target, Instant from, Instant to) {
        return new AdminAuditFilter(UUID.fromString(ACTOR.principalId()), AuditSamples.ENTRY_UPDATED.target().module(),
                AuditSamples.ENTRY_UPDATED.code(), AuditSamples.ENTRY_UPDATED.target().type(),
                target, "cd", from, to);
    }

    private void append(String target) {
        recorder.record(ACTOR, AuditSamples.ENTRY_UPDATED, target, new CityCode("cd"),
                "恢复", Map.of("enabled", true));
    }

    private long count(String target) {
        return jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=?").param(target).query(Long.class)
                .single();
    }
}
