package com.studentunion.incentive.persistence;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.incentive.application.ledger.AdminAccountQueries;
import com.studentunion.incentive.application.ledger.ManualAdjustmentService;
import com.studentunion.incentive.application.ledger.view.AdjustmentReceipt;
import com.studentunion.incentive.application.ledger.view.AdminAccountSnapshot;
import com.studentunion.incentive.domain.adjustment.AdjustmentDirection;
import com.studentunion.incentive.domain.adjustment.AdjustmentKind;
import com.studentunion.incentive.domain.adjustment.ManualAdjustment;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

import static com.studentunion.incentive.domain.adjustment.AdjustmentDirection.CREDIT;
import static com.studentunion.incentive.domain.adjustment.AdjustmentDirection.DEBIT;
import static com.studentunion.incentive.domain.adjustment.AdjustmentKind.POINTS;
import static com.studentunion.incentive.domain.adjustment.AdjustmentKind.REPUTATION;
import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles({"dev", "test"})
@DisplayName("人工调账事务、幂等回执与账户行锁")
class IncentiveAdminAdjustmentPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired JdbcClient jdbc;
    @Autowired ManualAdjustmentService adjustments;
    @Autowired AdminAccountQueries queries;
    @Autowired PointsAccountPort auctionPoints;

    private final CurrentUser actor = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));

    @ParameterizedTest
    @EnumSource(AdjustmentKind.class)
    @DisplayName("两本账分别追加人工贷记和借记，回执可与流水和审计互相核对")
    void recordsBothDirections(AdjustmentKind kind) {
        UUID user = member();
        AdjustmentReceipt credit = adjust(user, kind, CREDIT, 30);
        AdjustmentReceipt debit = adjust(user, kind, DEBIT, 7);

        assertThat(credit.balanceBefore()).isZero();
        assertThat(credit.balanceAfter()).isEqualTo(30);
        assertThat(debit.balanceBefore()).isEqualTo(30);
        assertThat(debit.balanceAfter()).isEqualTo(23);
        AdminAccountSnapshot account = queries.account(user);
        assertThat(account.availablePoints()).isEqualTo(kind == POINTS ? 23 : 0);
        assertThat(account.reputationScore()).isEqualTo(kind == REPUTATION ? 23 : 0);
        if (kind == POINTS) {
            assertThat(queries.points(user, PageQuery.of(0)).items()).anySatisfy(row -> {
                assertThat(row.id()).isEqualTo(debit.ledgerEntryId());
                assertThat(row.entryType()).isEqualTo("MANUAL_DEBIT");
                assertThat(row.availableDelta()).isEqualTo(-7);
            });
        } else {
            assertThat(queries.reputation(user, PageQuery.of(0)).items()).anySatisfy(row -> {
                assertThat(row.id()).isEqualTo(debit.ledgerEntryId());
                assertThat(row.eventType()).isEqualTo("MANUAL_DEBIT");
                assertThat(row.delta()).isEqualTo(-7);
            });
        }
        assertThat(jdbc.sql("""
                SELECT count(*) FROM admin_audit_log WHERE target_id=? AND actor_user_id=?
                AND detail_json->>'direction'='DEBIT' AND detail_json->>'amount'='7'
                AND detail_json->>'adjustmentKind'=? AND detail_json->>'ledgerEntryId'=?
                """).params(user.toString(), UUID.fromString(actor.principalId()), kind.name(),
                        debit.ledgerEntryId().toString()).query(Integer.class).single()).isOne();
    }

    @Test
    @DisplayName("人工信誉跨过 10 与 20 点不创建积分分录")
    void neverGrantsMilestones() {
        UUID user = member();

        adjust(user, REPUTATION, CREDIT, 25);

        assertThat(queries.points(user, PageQuery.of(0)).isEmpty()).isTrue();
        assertThat(queries.account(user).availablePoints()).isZero();
    }

    @ParameterizedTest
    @EnumSource(AdjustmentKind.class)
    @DisplayName("后续入账改变余额后仍可用同一键取回原始借记回执")
    void replaysHistoricalDebit(AdjustmentKind kind) {
        UUID user = member();
        adjust(user, kind, CREDIT, 5);
        ManualAdjustment command = command(kind, DEBIT, 4);
        AdjustmentReceipt original = adjustments.adjust(user, command, actor);
        adjust(user, kind, CREDIT, 10);

        assertThat(adjustments.adjust(user, command, actor)).isEqualTo(original);
        assertThat(auditCount(user)).isEqualTo(3);
    }

    @Test
    @DisplayName("并发重试同一业务键仅入账一次并返回相同回执")
    void concurrentRetries() throws Exception {
        UUID user = member();
        ManualAdjustment command = command(POINTS, CREDIT, 4);
        var start = new CountDownLatch(1);
        try (ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<AdjustmentReceipt> first = workers.submit(() -> {
                start.await();
                return adjustments.adjust(user, command, actor);
            });
            Future<AdjustmentReceipt> second = workers.submit(() -> {
                start.await();
                return adjustments.adjust(user, command, actor);
            });
            start.countDown();

            assertThat(first.get()).isEqualTo(second.get());
        }
        assertThat(queries.account(user).availablePoints()).isEqualTo(4);
        assertThat(auditCount(user)).isOne();
    }

    @Test
    @DisplayName("同键变更目标、账本、方向或金额均冲突")
    void rejectsConflictingFact() {
        UUID user = member();
        ManualAdjustment original = command(POINTS, CREDIT, 10);
        adjustments.adjust(user, original, actor);

        String key = original.idempotencyKey();
        for (ManualAdjustment changed : Set.of(new ManualAdjustment(POINTS, CREDIT, 11, key, "核对"),
                new ManualAdjustment(REPUTATION, CREDIT, 10, key, "核对"),
                new ManualAdjustment(POINTS, DEBIT, 10, key, "核对"))) {
            assertThatThrownBy(() -> adjustments.adjust(user, changed, actor)).isInstanceOf(ConflictException.class);
        }
        UUID other = member();
        assertThatThrownBy(() -> adjustments.adjust(other, original, actor)).isInstanceOf(ConflictException.class);
        assertThat(auditCount(user)).isOne();
    }

    @Test
    @DisplayName("系统事件键作为输入也只登记到人工命名空间")
    void isolatesManualNamespace() {
        UUID user = member();
        String systemKey = "referral:" + UUID.randomUUID();
        ManualAdjustment command = new ManualAdjustment(POINTS, CREDIT, 1, systemKey, "核对");

        adjustments.adjust(user, command, actor);

        assertThat(jdbc.sql("SELECT idempotency_key FROM incentive_journal_key WHERE idempotency_key IN (?,?)")
                .params(systemKey, command.journalKey()).query(String.class).list()).containsExactly("manual-adj:" + systemKey);
    }

    @Test
    @DisplayName("有竞拍担保但可用积分不足时，人工扣减整体回滚")
    void protectsFrozenHold() {
        UUID user = member();
        adjust(user, POINTS, CREDIT, 100);
        UUID bid = UUID.randomUUID();
        auctionPoints.freezeForAuction(user, UUID.randomUUID(), bid, 90, "auction-freeze:" + bid);

        assertThatThrownBy(() -> adjust(user, POINTS, DEBIT, 11)).isInstanceOf(BusinessException.class);

        assertThat(queries.account(user).frozenPoints()).isEqualTo(90);
        assertThat(queries.account(user).availablePoints()).isEqualTo(10);
        assertThat(auditCount(user)).isOne();
    }

    @Test
    @DisplayName("不存在的用户不能新调账且不创建账户")
    void requiresExistingMember() {
        UUID user = UUID.randomUUID();

        assertThatThrownBy(() -> adjust(user, POINTS, CREDIT, 5)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(queries.account(user)).isEqualTo(new AdminAccountSnapshot(user, 0, 0, 0, 0, 0));
    }

    @ParameterizedTest
    @EnumSource(AdjustmentKind.class)
    @DisplayName("风控停用账号后仍可追回相应账本的余额，重放返回同一借记回执")
    void debitSuspendedAccount(AdjustmentKind kind) {
        UUID user = member();
        adjust(user, kind, CREDIT, 15);
        jdbc.sql("UPDATE user_account SET status='SUSPENDED' WHERE id=?").param(user).update();
        ManualAdjustment debit = command(kind, DEBIT, 9);

        AdjustmentReceipt receipt = adjustments.adjust(user, debit, actor);

        assertThat(receipt.balanceBefore()).isEqualTo(15);
        assertThat(receipt.balanceAfter()).isEqualTo(6);
        assertThat(adjustments.adjust(user, debit, actor)).isEqualTo(receipt);
        assertThat(auditCount(user)).isEqualTo(2);
        if (kind == POINTS) {
            assertThat(queries.points(user, PageQuery.of(0)).items()).filteredOn("entryType", "MANUAL_DEBIT")
                    .extracting("id").containsExactly(receipt.ledgerEntryId());
        } else {
            assertThat(queries.reputation(user, PageQuery.of(0)).items()).filteredOn("eventType", "MANUAL_DEBIT")
                    .extracting("id").containsExactly(receipt.ledgerEntryId());
        }
    }

    @Test
    @DisplayName("含凭据的原因在会员流水及管理审计中均已脱敏")
    void redactsReason() {
        UUID user = member();
        ManualAdjustment command = new ManualAdjustment(POINTS, CREDIT, 3, UUID.randomUUID().toString(),
                "原单有 token=private-value");

        adjustments.adjust(user, command, actor);

        assertThat(queries.points(user, PageQuery.of(0)).items().getFirst().description())
                .isEqualTo("管理员调账：运营核账（详情已隐去）");
        assertThat(jdbc.sql("SELECT reason FROM admin_audit_log WHERE target_id=?")
                .param(user.toString()).query(String.class).single()).isEqualTo(command.reason());
    }

    private AdjustmentReceipt adjust(UUID user, AdjustmentKind kind, AdjustmentDirection direction, long amount) {
        return adjustments.adjust(user, command(kind, direction, amount), actor);
    }

    private ManualAdjustment command(AdjustmentKind kind, AdjustmentDirection direction, long amount) {
        return new ManualAdjustment(kind, direction, amount, UUID.randomUUID().toString(), "核对");
    }

    private UUID member() {
        UUID id = UUID.randomUUID();
        String code = id.toString().replace("-", "").toUpperCase(java.util.Locale.ROOT);
        jdbc.sql("INSERT INTO user_account(id,username,display_name,invite_code,status) VALUES (?,?,?,?,'ACTIVE')")
                .params(id, code, "测试会员", code).update();
        return id;
    }

    private int auditCount(UUID user) {
        return jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE target_id=?")
                .param(user.toString()).query(Integer.class).single();
    }
}
