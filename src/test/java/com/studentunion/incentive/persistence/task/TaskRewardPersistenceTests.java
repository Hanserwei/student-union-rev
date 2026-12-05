package com.studentunion.incentive.persistence.task;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import com.studentunion.incentive.PointsStanding;
import com.studentunion.incentive.application.task.TaskService;
import com.studentunion.incentive.application.task.view.TaskView;
import com.studentunion.incentive.domain.task.TaskStatus;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("个人任务进度与双账本领取")
class TaskRewardPersistenceTests {
    @Container @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired JdbcClient jdbc;
    @Autowired TaskService tasks;
    @Autowired PointsAccountPort accounts;

    private final UUID task = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();

    @BeforeEach
    void taskDefinition() {
        jdbc.sql("""
                INSERT INTO incentive_task (id, code, title, description, target_value, reward_points,
                    reward_reputation, enabled, sort_order) VALUES (?, ?, '三次签到', '完成三次签到', 3, 40, 2, true, 0)
                """).params(task, "TASK" + task.toString().replace("-", "")).update();
    }

    @Test
    @DisplayName("未达标的会员无法使用其他会员已完成的进度")
    void isolatesOwner() {
        tasks.recordProgress(UUID.randomUUID(), task, 3);

        assertThatThrownBy(() -> tasks.claim(owner, task)).isInstanceOf(BusinessException.class);

        assertThat(tasks.list(owner)).filteredOn(row -> row.id().equals(task)).singleElement()
                .satisfies(row -> {
                    assertThat(row.status()).isEqualTo(TaskStatus.IN_PROGRESS);
                    assertThat(row.currentValue()).isZero();
                });
        assertThat(accounts.getStanding(owner)).isEqualTo(new PointsStanding(owner, 0, 0, 0));
    }

    @Test
    @DisplayName("累计值乱序重放保持可领取，领取后重试返回冲突且两份流水各一条")
    void grantsBothBalancesOnce() {
        tasks.recordProgress(owner, task, 3);
        tasks.recordProgress(owner, task, 2);
        assertThat(tasks.list(owner)).filteredOn(row -> row.id().equals(task)).singleElement()
                .extracting(TaskView::status).isEqualTo(TaskStatus.CLAIMABLE);

        TaskView claimed = tasks.claim(owner, task);
        tasks.recordProgress(owner, task, 5);

        assertThat(claimed.status()).isEqualTo(TaskStatus.CLAIMED);
        assertThat(claimed.claimedAt()).isNotNull();
        assertThatThrownBy(() -> tasks.claim(owner, task)).isInstanceOf(ConflictException.class);
        assertThat(accounts.getStanding(owner)).isEqualTo(new PointsStanding(owner, 40, 0, 2));
        assertThat(jdbc.sql("SELECT count(*) FROM points_ledger WHERE user_id = ?")
                .param(owner).query(Long.class).single()).isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM reputation_event WHERE user_id = ?")
                .param(owner).query(Long.class).single()).isOne();
    }

    @Test
    @DisplayName("并发领取同一任务只有一人次获得奖励")
    void concurrentClaims() throws Exception {
        tasks.recordProgress(owner, task, 3);
        var start = new CountDownLatch(1);
        Callable<Boolean> claim = () -> {
            start.await();
            try {
                tasks.claim(owner, task);
                return true;
            } catch (ConflictException duplicate) {
                return false;
            }
        };

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> first = executor.submit(claim);
            Future<Boolean> second = executor.submit(claim);
            start.countDown();

            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(accounts.getStanding(owner)).isEqualTo(new PointsStanding(owner, 40, 0, 2));
    }

    @Test
    @DisplayName("信誉记账失败时回滚领取标记与先写入的积分流水")
    void failedReputationRollsBackClaim() {
        tasks.recordProgress(owner, task, 3);
        jdbc.sql("INSERT INTO incentive_account(user_id, reputation_score) VALUES (?, ?)")
                .params(owner, Long.MAX_VALUE).update();

        assertThatThrownBy(() -> tasks.claim(owner, task)).isInstanceOf(ArithmeticException.class);

        assertThat(tasks.list(owner)).filteredOn(row -> row.id().equals(task)).singleElement()
                .extracting(TaskView::status).isEqualTo(TaskStatus.CLAIMABLE);
        assertThat(accounts.getStanding(owner)).isEqualTo(new PointsStanding(owner, 0, 0, Long.MAX_VALUE));
        assertThat(jdbc.sql("SELECT count(*) FROM points_ledger WHERE user_id = ?")
                .param(owner).query(Long.class).single()).isZero();
    }
}
