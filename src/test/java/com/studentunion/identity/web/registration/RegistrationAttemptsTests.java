package com.studentunion.identity.web.registration;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("注册尝试的进程内配额")
class RegistrationAttemptsTests {
    private final AtomicLong now = new AtomicLong();
    private final RegistrationAttempts attempts = new RegistrationAttempts(now::get, 2, Duration.ofMinutes(1), 2);

    @Test
    @DisplayName("同一地址并发提交也只能获得两次配额")
    void parallelAttemptsShareOneQuota() {
        long admitted = IntStream.range(0, 30).parallel().filter(i -> attempts.retryAfterSeconds("a") == 0).count();

        assertThat(admitted).isEqualTo(2);
    }

    @Test
    @DisplayName("一个地址用尽配额时另一个地址可注册")
    void addressesAreIndependent() {
        attempts.retryAfterSeconds("a");
        attempts.retryAfterSeconds("a");

        assertThat(attempts.retryAfterSeconds("a")).isEqualTo(60);
        assertThat(attempts.retryAfterSeconds("b")).isZero();
    }

    @Test
    @DisplayName("容量已满时新地址等待最早窗口到期")
    void reclaimsExpiredWindow() {
        attempts.retryAfterSeconds("a");
        now.set(Duration.ofSeconds(30).toNanos());
        attempts.retryAfterSeconds("b");

        now.set(Duration.ofSeconds(60).toNanos() - 1);
        assertThat(attempts.retryAfterSeconds("c")).isEqualTo(1);

        now.incrementAndGet();
        assertThat(attempts.retryAfterSeconds("c")).isZero();
    }
}
