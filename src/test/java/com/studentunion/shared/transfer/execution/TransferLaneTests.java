package com.studentunion.shared.transfer.execution;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@DisplayName("传输方向并发配额")
class TransferLaneTests {
    @Test
    @DisplayName("导出占满时立即拒绝另一导出，导入仍可运行，释放后导出槽位可复用")
    void independentLimits() throws Exception {
        var release = new CountDownLatch(1);
        var imported = new CountDownLatch(1);
        try (var exports = new TransferLane("export", 1); var imports = new TransferLane("import", 1)) {
            assertThat(exports.execute(UUID.randomUUID(), () -> {
                try {
                    release.await();
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            })).isTrue();

            assertThat(exports.execute(UUID.randomUUID(), () -> {
            })).isFalse();
            assertThat(imports.execute(UUID.randomUUID(), imported::countDown)).isTrue();
            assertThat(imported.await(2, TimeUnit.SECONDS)).isTrue();

            release.countDown();
            await().until(() -> exports.available() == 1);
        }
    }
}
