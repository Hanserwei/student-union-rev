package com.studentunion.identity.web.registration;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.function.LongSupplier;

/** 每个来源从首次提交起独立计时；记录按到期顺序排列，以便按需回收闲置地址。 */
final class RegistrationAttempts {
    private final LinkedHashMap<String, Window> addresses = new LinkedHashMap<>();
    private final LongSupplier nanoTime;
    private final int limit;
    private final long windowNanos;
    private final int capacity;

    RegistrationAttempts(LongSupplier nanoTime, int limit, Duration duration, int capacity) {
        if (limit < 1 || duration.compareTo(Duration.ofSeconds(1)) < 0 || capacity < 1) {
            throw new IllegalArgumentException("注册限流需要正数配额、至少一秒的窗口和正数地址容量");
        }
        this.nanoTime = nanoTime;
        this.limit = limit;
        this.windowNanos = duration.toNanos();
        this.capacity = capacity;
    }

    /** 原子地占用一次配额。返回零表示放行，正数是向上取整的等待秒数。 */
    synchronized long retryAfterSeconds(String address) {
        // 单调计时避免系统时间校准延长或提前重置配额。
        long now = nanoTime.getAsLong();
        while (!addresses.isEmpty() && now - addresses.firstEntry().getValue().startedAt() >= windowNanos) {
            addresses.pollFirstEntry();
        }
        Window current = addresses.get(address);
        if (current == null) {
            // 达到容量时保留已有窗口，防止来源轮换驱逐活跃计数。
            if (addresses.size() >= capacity) {
                return remainingSeconds(now, addresses.firstEntry().getValue());
            }
            addresses.put(address, new Window(now, 1));
        } else if (current.attempts() >= limit) {
            return remainingSeconds(now, current);
        } else {
            addresses.put(address, new Window(current.startedAt(), current.attempts() + 1));
        }
        return 0;
    }

    private long remainingSeconds(long now, Window window) {
        long remaining = windowNanos - (now - window.startedAt());
        return Math.ceilDiv(remaining, Duration.ofSeconds(1).toNanos());
    }

    /**
     * 单个来源地址的注册限流窗口，按单调时钟计算到期。
     *
     * @param startedAt 该来源首次占用配额的单调时钟读数，单位为纳秒
     * @param attempts 当前计时窗口内已占用的提交次数，从首次提交的 1 开始累计
     */
    private record Window(long startedAt, int attempts) {}
}
