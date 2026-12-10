package com.studentunion.shared.transfer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;

import com.studentunion.shared.transfer.job.TransferStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = {"app.transfer.export-concurrency=1", "app.transfer.queue-capacity=1"})
@DisplayName("运行中取消及持久队列背压")
class TransferCancellationPersistenceTests extends TransferHttpFixture {
    @Autowired
    DataSource dataSource;

    @Test
    @DisplayName("取消运行中的导出后终态不可覆盖，工作线程退出时删除半成品且审计关联本次请求")
    void cancelRunning() throws Exception {
        UUID id;
        try (Connection blocker = blockUsers()) {
            id = blockedExport();
            long version = jobs.detail(id).version();

            var response = write(post(JOBS + "/" + id + "/cancel"),
                    json.createObjectNode().put("expectedVersion", version))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED")).andReturn()
                    .getResponse();
            assertThat(jdbc.sql(
                    "SELECT trace_id FROM admin_audit_log WHERE target_id = ? AND action = 'DATA_TRANSFER_CANCELLED'")
                    .param(id.toString()).query(String.class).single()).isEqualTo(response.getHeader("X-Request-Id"));
            blocker.rollback();
        }

        await().atMost(Duration.ofSeconds(10)).until(() -> !Files.exists(volume.resolve(id.toString())));
        mvc.perform(get(JOBS + "/" + id + "/result")).andExpect(status().isNotFound());
        assertThat(jobs.detail(id).status()).isEqualTo(TransferStatus.CANCELLED);
    }

    @Test
    @DisplayName("运行槽和等待槽均被占用时拒绝额外导出，取消等待项后可立即再次提交")
    void boundedQueue() throws Exception {
        try (Connection blocker = blockUsers()) {
            UUID running = blockedExport();
            UUID queued = submit(export("users", "CSV", "KEYSET"));

            write(post(JOBS + "/exports"), export("users", "XLSX", "CURSOR"))
                    .andExpect(status().isServiceUnavailable());
            write(post(JOBS + "/" + queued + "/cancel"), json.createObjectNode().put("expectedVersion", 0))
                    .andExpect(status().isOk());
            UUID replacement = submit(export("users", "CSV", "KEYSET"));
            blocker.rollback();

            assertThat(finished(running).required("status").asString()).isEqualTo("SUCCEEDED");
            assertThat(finished(replacement).required("status").asString()).isEqualTo("SUCCEEDED");
        }
    }

    @Test
    @DisplayName("领取任务后旧的待办版本取消返回 409 并保留运行中的任务")
    void staleCancellation() throws Exception {
        try (Connection blocker = blockUsers()) {
            UUID id = blockedExport();

            write(post(JOBS + "/" + id + "/cancel"), json.createObjectNode().put("expectedVersion", 0))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
            blocker.rollback();
            assertThat(finished(id).required("status").asString()).isEqualTo("SUCCEEDED");
        }
    }

    @Test
    @Sql("/dashboard/users.sql")
    @DisplayName("取消正在等待日锁的导入能保留首批及计数，回滚在途批次并删除原件和错误表")
    void cancelImportBetweenCommits() throws Exception {
        StringBuilder csv = new StringBuilder("telegramUserId,statDate,messageCount,sampledAt\n");
        csv.append("123,2020-02-01,无效,2020-02-01T12:00:00Z\n");
        csv.append("123,2020-02-01,5,2020-02-01T12:00:00Z\n".repeat(252));
        csv.append("123,2020-02-02,7,2020-02-02T12:00:00Z\n");
        var file = new MockMultipartFile("file", "samples.csv", "text/csv",
                csv.toString().getBytes(StandardCharsets.UTF_8));

        UUID id;
        try (Connection connection = dataSource.getConnection(); var lock = connection.createStatement()) {
            connection.setAutoCommit(false);
            lock.execute("SELECT pg_advisory_xact_lock(19544, DATE '2020-02-02' - DATE '1970-01-01')");
            id = UUID.fromString(
                    body(upload(file, "PG_UNNEST").andExpect(status().isAccepted())).required("id").asString());
            await().atMost(Duration.ofSeconds(10)).until(() -> jobs.detail(id).processedRows() == 253
                    && jdbc.sql(
                            "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE locktype = 'advisory' AND classid = 19544 AND NOT granted)")
                            .query(Boolean.class).single());

            write(post(JOBS + "/" + id + "/cancel"),
                    json.createObjectNode().put("expectedVersion", jobs.detail(id).version()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.failedRows").value(1));
            connection.rollback();
        }

        await().atMost(Duration.ofSeconds(10)).until(() -> !Files.exists(volume.resolve(id.toString())));
        assertThat(jdbc.sql("SELECT stat_date::text FROM speech_daily_stat").query(String.class).list())
                .containsExactly("2020-02-01");
        assertThat(jobs.detail(id).processedRows()).isEqualTo(253);
    }

    private Connection blockUsers() throws SQLException {
        Connection connection = dataSource.getConnection();
        connection.setAutoCommit(false);
        try (var statement = connection.createStatement()) {
            statement.execute("LOCK TABLE user_account IN ACCESS EXCLUSIVE MODE");
        }
        return connection;
    }

    private UUID blockedExport() throws Exception {
        UUID id = submit(export("users", "CSV", "CURSOR"));
        await().atMost(Duration.ofSeconds(10)).until(() -> jobs.detail(id).status() == TransferStatus.RUNNING
                && Files.exists(volume.resolve(id.toString()).resolve("result.csv")));
        return id;
    }
}
