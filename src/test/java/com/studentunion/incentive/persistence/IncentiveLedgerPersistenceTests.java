package com.studentunion.incentive.persistence;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.incentive.PointsStanding;
import com.studentunion.shared.error.BusinessException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles({"dev", "test"})
@DisplayName("跨场次账户行锁与 PostgreSQL 账本约束")
class IncentiveLedgerPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired PointsAccountPort accounts;
    @Autowired JdbcClient jdbc;

    @Test
    @DisplayName("余额只够一次全额冻结时，两个场次并发争用只允许一个成交担保")
    void serializesConcurrentFreezes() throws Exception {
        UUID user = withBalance(100);
        var start = new CountDownLatch(1);
        Callable<Boolean> request = () -> {
            start.await();
            UUID bid = UUID.randomUUID();
            try {
                accounts.freezeForAuction(user, UUID.randomUUID(), bid, 100, "auction-freeze:" + bid);
                return true;
            } catch (BusinessException insufficient) {
                return false;
            }
        };

        try (ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> first = workers.submit(request);
            Future<Boolean> second = workers.submit(request);
            start.countDown();
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
        }

        assertThat(accounts.getStanding(user)).isEqualTo(new PointsStanding(user, 0, 100, 0));
        assertThat(jdbc.sql("SELECT count(*) FROM points_ledger WHERE user_id=?").param(user)
                .query(Integer.class).single()).isOne();
    }

    @Test
    @DisplayName("同一冻结键即使已耗尽可用余额，重放仍按已成功的操作返回")
    void replaysBeforeCheckingFunds() {
        UUID user = withBalance(200);
        UUID auction = UUID.randomUUID();
        UUID bid = UUID.randomUUID();
        String key = "auction-freeze:" + bid;

        accounts.freezeForAuction(user, auction, bid, 200, key);
        accounts.freezeForAuction(user, auction, bid, 200, key);

        assertThat(accounts.getStanding(user)).isEqualTo(new PointsStanding(user, 0, 200, 0));
    }

    @Test
    @DisplayName("不同账户并发提交相同业务键均成功返回，只有一人的余额发生变动")
    void serializesSameKeyAcrossAccounts() throws Exception {
        UUID first = withBalance(200);
        UUID second = withBalance(200);
        UUID bid = UUID.randomUUID();
        UUID auction = UUID.randomUUID();
        String key = "auction-freeze:" + bid;
        var start = new CountDownLatch(1);

        try (ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Void>> calls = List.of(first, second).stream().map(user -> workers.<Void>submit(() -> {
                start.await();
                accounts.freezeForAuction(user, auction, bid, 100, key);
                return null;
            })).toList();
            start.countDown();
            for (Future<Void> call : calls) {
                call.get();
            }
        }

        assertThat(List.of(accounts.getStanding(first).frozenPoints(), accounts.getStanding(second).frozenPoints()))
                .containsExactlyInAnyOrder(100L, 0L);
        assertThat(jdbc.sql("SELECT count(*) FROM points_ledger WHERE idempotency_key=?")
                .param(key).query(Integer.class).single()).isOne();
    }

    @Test
    @DisplayName("已成功分录用新用户和错误金额重投，仍幂等返回且无需开户")
    void skipsReplayedKeyWithoutOpeningAccount() {
        UUID user = withBalance(100);
        UUID unknown = UUID.randomUUID();
        UUID bid = UUID.randomUUID();
        UUID auction = UUID.randomUUID();
        String key = "auction-freeze:" + bid;
        accounts.freezeForAuction(user, auction, bid, 100, key);

        accounts.freezeForAuction(unknown, auction, bid, -5, key);

        assertThat(jdbc.sql("SELECT count(*) FROM incentive_account WHERE user_id=?").param(unknown)
                .query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("积分与信誉分表追加也不能使用同一个全局业务键")
    void enforcesKeyAcrossBothBooks() {
        UUID user = withBalance(100);
        UUID bid = UUID.randomUUID();
        String key = "auction-freeze:" + bid;
        accounts.freezeForAuction(user, UUID.randomUUID(), bid, 100, key);

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO reputation_event (id,user_id,event_type,delta,balance_after,idempotency_key,
                    reference_type,reference_id,description,occurred_at)
                VALUES (gen_random_uuid(),?,'REPORT_EVIDENCE_VERIFIED',1,1,?,'REPORT',gen_random_uuid(),'测试',now())
                """).params(user, key).update()).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.sql("SELECT count(*) FROM reputation_event WHERE idempotency_key=?")
                .param(key).query(Integer.class).single()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"-1,0,0,0", "0,-1,0,0", "0,0,-1,0", "0,0,0,-1", "9223372036854775807,1,0,0"})
    @DisplayName("数据库拒绝负余额、负篇数及合计溢出")
    void checksAccountBalances(long available, long frozen, long reputation, int count) {
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO incentive_account (user_id,available_points,frozen_points,reputation_score,approved_report_count)
                VALUES (?,?,?,?,?)
                """).params(UUID.randomUUID(), available, frozen, reputation, count).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @CsvSource({"AUCTION_FREEZE,-50,30", "AUCTION_REFUND,20,-40", "AUCTION_SETTLE_DEDUCT,-40,-40",
            "REPORT_BASE,100,10", "REPORT_BASE,-5,0", "UNKNOWN_TYPE,1,0"})
    @DisplayName("数据库检查积分分录的类型、收付方向及冻结守恒")
    void checksPostingDirections(String type, long available, long frozen) {
        UUID user = withBalance(0);

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO points_ledger (id,user_id,entry_type,available_delta,frozen_delta,available_balance_after,
                    frozen_balance_after,idempotency_key,reference_type,reference_id,description,occurred_at)
                VALUES (gen_random_uuid(),?,?,?,?,0,0,'invalid','TEST',?,'测试',now())
                """).params(user, type, available, frozen, user).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("积分流水的幂等键在不同账户间也具有唯一性")
    void enforcesGlobalPointsKey() {
        UUID first = withBalance(100);
        UUID other = withBalance(100);
        UUID bid = UUID.randomUUID();
        accounts.freezeForAuction(first, UUID.randomUUID(), bid, 100, "auction-freeze:" + bid);

        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO points_ledger SELECT gen_random_uuid(),?,entry_type,available_delta,frozen_delta,
                    available_balance_after,frozen_balance_after,idempotency_key,reference_type,reference_id,description,occurred_at
                    FROM points_ledger WHERE user_id=?
                """).params(other, first).update()).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("信誉流水的幂等键在不同账户间也具有唯一性")
    void enforcesGlobalReputationKey() {
        UUID first = withBalance(0);
        UUID other = withBalance(0);
        String key = "test-reputation:" + first;
        String query = """
                INSERT INTO reputation_event (id,user_id,event_type,delta,balance_after,idempotency_key,
                    reference_type,reference_id,description,occurred_at)
                VALUES (gen_random_uuid(),?,'REPORT_EVIDENCE_VERIFIED',1,1,?,'REPORT',gen_random_uuid(),'测试',now())
                """;
        jdbc.sql(query).params(first, key).update();

        assertThatThrownBy(() -> jdbc.sql(query).params(other, key).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private UUID withBalance(long points) {
        UUID user = UUID.randomUUID();
        jdbc.sql("INSERT INTO incentive_account (user_id,available_points) VALUES (?,?)").params(user, points).update();
        return user;
    }
}
