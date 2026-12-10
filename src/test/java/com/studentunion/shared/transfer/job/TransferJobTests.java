package com.studentunion.shared.transfer.job;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.*;

@DisplayName("传输任务乐观锁与状态机")
class TransferJobTests {
    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final TransferJob job = new TransferJob(UUID.randomUUID());

    @Test
    @DisplayName("取消已经提交过批次的任务后，旧工作线程不能发布附件")
    void cancelledCannotPublish() {
        job.start(now);
        job.progress(10, 2);
        ReflectionTestUtils.setField(job, "version", 3L);

        job.cancel(3, now.plusSeconds(1));

        assertThatThrownBy(() -> job.succeed(10, "result.xlsx", null, 100, now)).isInstanceOf(ConflictException.class);
        assertThat(job.status()).isEqualTo(TransferStatus.CANCELLED);
    }

    @Test
    @DisplayName("过时版本不能取消正在运行的任务")
    void staleCancel() {
        job.start(now);
        ReflectionTestUtils.setField(job, "version", 2L);

        assertThatThrownBy(() -> job.cancel(1, now)).isInstanceOf(ConflictException.class);
        assertThat(job.status()).isEqualTo(TransferStatus.RUNNING);
    }

    @Test
    @DisplayName("工作线程不能用较旧的绝对进度覆盖已发布的计数")
    void monotonicProgress() {
        job.start(now);
        job.progress(20, 1);

        assertThatThrownBy(() -> job.progress(19, 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("终态任务不能再次被领取")
    void noDuplicateClaim() {
        job.start(now);
        job.fail("文件无法读取", now);

        assertThatThrownBy(() -> job.start(now)).isInstanceOf(ConflictException.class);
    }
}
