package com.studentunion.identity.application.bootstrap;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.domain.account.UserAccountRepository;
import com.studentunion.identity.domain.account.UserCredentialRepository;
import com.studentunion.identity.infrastructure.admin.AccountGovernanceStore;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"spring.datasource.hikari.transaction-isolation=TRANSACTION_REPEATABLE_READ",
        "app.identity.bootstrap-admin.enabled=true"})
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@DisplayName("并发冷启动的治理锁和事务快照")
class AdminBootstrapConcurrencyPersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired AccountGovernanceStore store;
    @Autowired UserAccountRepository accounts;
    @Autowired UserCredentialRepository credentials;
    @Autowired PasswordEncoder passwords;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired TransactionTemplate transactions;
    @Autowired JdbcClient jdbc;
    @Autowired Clock clock;
    @Autowired ObjectProvider<AdminBootstrapRunner> startupRunner;

    @Test
    @DisplayName("test 环境即使继承部署开关，也不会自动启动管理员引导")
    void skipsAutomaticBootstrapDuringTests() {
        assertThat(startupRunner.getIfAvailable()).isNull();
    }

    @Test
    @DisplayName("连接池默认可重复读时，两实例使用不同用户名并发引导也只创建一个管理员")
    void competingRunnersReadCommittedRoles() throws Exception {
        assertThat(jdbc.sql("SHOW transaction_isolation").query(String.class).single()).isEqualTo("repeatable read");
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> attempts = Objects.requireNonNull(transactions.execute(status -> {
                store.lockAdministratorGovernance();
                List<Future<?>> workers = List.of(pool.submit(() -> runBootstrap("FirstCandidate")),
                        pool.submit(() -> runBootstrap("SecondCandidate")));
                // 观察两实例同时等待测试事务持有的治理锁，确保它们在首次建号前均已执行首条语句。
                await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until(() -> waitingForGovernanceLock() == 2);
                return workers;
            }));
            for (Future<?> attempt : attempts) {
                attempt.get(10, TimeUnit.SECONDS);
            }
        }
        assertThat(jdbc.sql("SELECT count(*) FROM user_role WHERE role='ADMIN'").query(Long.class).single()).isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM user_credential").query(Long.class).single()).isOne();
    }

    private void runBootstrap(String username) {
        var properties = new AdminBootstrapProperties(true, username, "FirstBoot123");
        var runner = new AdminBootstrapRunner(properties, store, accounts, credentials, passwords, transactionManager, clock);
        runner.run(new DefaultApplicationArguments());
    }

    private int waitingForGovernanceLock() {
        return jdbc.sql("""
                SELECT count(*) FROM pg_locks waiting JOIN pg_locks held USING (locktype, database, classid, objid, objsubid)
                WHERE held.pid=pg_backend_pid() AND held.granted AND held.locktype='advisory' AND NOT waiting.granted
                """).query(Integer.class).single();
    }
}
