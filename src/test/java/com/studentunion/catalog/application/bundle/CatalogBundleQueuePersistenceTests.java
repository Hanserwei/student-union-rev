package com.studentunion.catalog.application.bundle;

import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;

import com.studentunion.shared.transfer.files.TransferWorkspace;

import static com.studentunion.catalog.application.bundle.BundleSamples.manifest;
import static com.studentunion.catalog.application.bundle.BundleSamples.zip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("车库资料包连续上传的默认队列配额")
class CatalogBundleQueuePersistenceTests extends BundleHttpFixture {
    @Autowired
    DataSource dataSource;
    @MockitoSpyBean
    TransferWorkspace workspace;

    @Test
    @DisplayName("工作卷可用空间不足时返回 503，既不登记任务也不留下原件")
    void rejectsBeyondDiskCapacity() throws Exception {
        doReturn(0L).when(workspace).usableBytes();
        long jobsBefore = count("SELECT count(*) FROM admin_data_transfer_job");
        long filesBefore = files("transfer");

        submitPart(1).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("传输工作目录剩余空间不足，请稍后重试"));

        assertThat(count("SELECT count(*) FROM admin_data_transfer_job")).isEqualTo(jobsBefore);
        assertThat(files("transfer")).isEqualTo(filesBefore);
    }

    @Test
    @DisplayName("首卷运行时可再排队 32 卷，额外一卷返回 503，释放后所有已接收分卷完成导入")
    void queuesPartsWithoutIncreasingConcurrency() throws Exception {
        try (Connection blocker = dataSource.getConnection(); Statement lock = blocker.createStatement()) {
            blocker.setAutoCommit(false);
            // 暂停导入时的字典读取，避免小文件在后续分卷入队前就已完成。
            lock.execute("LOCK TABLE tag_group IN ACCESS EXCLUSIVE MODE");
            for (int part = 1; part <= 33; part++) {
                submitPart(part).andExpect(status().isAccepted());
            }

            await().atMost(Duration.ofSeconds(10))
                    .until(() -> count("SELECT count(*) FROM admin_data_transfer_job WHERE status = 'RUNNING'") == 1);
            assertThat(count("SELECT count(*) FROM admin_data_transfer_job WHERE status = 'PENDING'")).isEqualTo(32);
            submitPart(34).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
                    .andExpect(jsonPath("$.detail").value("该方向的任务队列已满，请稍后重试"));
            blocker.rollback();
        }

        await().atMost(Duration.ofSeconds(30)).until(() -> count("""
                SELECT count(*) FROM admin_data_transfer_job WHERE status = 'SUCCEEDED' AND failed_rows = 0
                """) == 33);
        assertThat(count("SELECT count(*) FROM listing")).isEqualTo(33);
    }

    private ResultActions submitPart(int part) throws Exception {
        String name = "part-%03d".formatted(part);
        String row = """
                {"displayCode":"%s","stageName":"测试草稿"}
                """.formatted(name);
        return upload(JOBS + "/imports/catalog-bundle", name + ".zip", zip(manifest(row), Map.of()), Map.of());
    }
}
