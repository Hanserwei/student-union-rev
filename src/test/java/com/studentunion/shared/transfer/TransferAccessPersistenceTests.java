package com.studentunion.shared.transfer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;

import com.studentunion.shared.transfer.files.TransferCleanup;
import com.studentunion.shared.transfer.files.TransferWorkspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "app.transfer.cleanup-interval=150ms")
@DisplayName("任务权限和文件保留期")
class TransferAccessPersistenceTests extends TransferHttpFixture {
    @Autowired
    TransferCleanup cleanup;
    @Autowired
    TransferWorkspace files;

    @Test
    @DisplayName("孤立文件清扫只回收带受管标记的任务目录")
    void preservesUnrelatedDirectory() throws Exception {
        Path managed = files.create(UUID.randomUUID());
        Path unrelated = Files.createDirectory(volume.resolve(UUID.randomUUID().toString()));
        FileTime old = FileTime.from(Instant.now().minus(Duration.ofDays(2)));
        Files.setLastModifiedTime(managed, old);
        Files.setLastModifiedTime(unrelated, old);

        cleanup.sweep();

        assertThat(managed).doesNotExist();
        assertThat(unrelated).isDirectory();
    }

    @Test
    @WithMockUser(roles = "MEMBER")
    @DisplayName("会员无法通过已知标识下载后台附件")
    void memberCannotDownload() throws Exception {
        mvc.perform(get(JOBS + "/" + UUID.randomUUID() + "/result")).andExpect(status().isForbidden());
    }

    @Test
    @WithAnonymousUser
    @DisplayName("游客访问任务列表须先登录")
    void guestCannotList() throws Exception {
        mvc.perform(get(JOBS)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("管理会话缺少 CSRF 时不能提交任务")
    void csrfRequired() throws Exception {
        mvc.perform(post(JOBS + "/exports").contentType("application/json")
                .content("{\"dataset\":\"users\",\"format\":\"CSV\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("过期附件立即拒绝下载并由清扫器删除，任务详情仍可追溯")
    void expireFile() throws Exception {
        UUID id = submit(export("users", "CSV", "KEYSET"));
        assertThat(finished(id).required("resultAvailable").asBoolean()).isTrue();
        jdbc.sql("UPDATE admin_data_transfer_job SET finished_at = now() - INTERVAL '2 days' WHERE id = ?").param(id)
                .update();

        mvc.perform(get(JOBS + "/" + id + "/result")).andExpect(status().isNotFound());
        await().atMost(Duration.ofSeconds(5)).until(() -> !Files.exists(volume.resolve(id.toString())));
        assertThat(jobs.detail(id).resultAvailable()).isFalse();
    }

    @Test
    @DisplayName("产物被符号链接替换时仍不能下载工作目录外的文件")
    void rejectSymbolicLink() throws Exception {
        UUID id = submit(export("users", "CSV", "KEYSET"));
        finished(id);
        Path target = Files.createTempFile(volume, "private-", ".txt");
        Path file = volume.resolve(id.toString()).resolve("result.csv");
        Files.delete(file);
        Files.createSymbolicLink(file, target);

        mvc.perform(get(JOBS + "/" + id + "/result")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("列表在状态与创建人交集内分页并返回任务标识")
    void listByCreatorAndStatus() throws Exception {
        UUID id = submit(export("users", "CSV", "KEYSET"));
        finished(id);
        mvc.perform(get(JOBS).param("status", "SUCCEEDED").param("createdBy", "00000000-0000-0000-0000-000000000001")
                .param("size", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(id.toString()));
    }
}
