package com.studentunion.shared.transfer.execution;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 每个方向一个固定并发执行器。额外等待项留在数据库，进程内仅占用已获得执行配额的标识。 */
final class TransferLane implements AutoCloseable {
    private final Semaphore permits;
    private final Set<UUID> claimed = ConcurrentHashMap.newKeySet();
    private final ThreadPoolExecutor pool;

    TransferLane(String name, int concurrency) {
        permits = new Semaphore(concurrency);
        pool = new ThreadPoolExecutor(concurrency, concurrency, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(concurrency),
                Thread.ofPlatform().daemon().name("transfer-" + name + "-", 0).factory());
    }

    boolean execute(UUID id, Runnable work) {
        if (!permits.tryAcquire())
            return false;
        if (!claimed.add(id)) {
            permits.release();
            return false;
        }
        try {
            pool.execute(() -> {
                try {
                    work.run();
                } finally {
                    claimed.remove(id);
                    permits.release();
                }
            });
            return true;
        } catch (RejectedExecutionException stopped) {
            claimed.remove(id);
            permits.release();
            return false;
        }
    }

    int available() { return permits.availablePermits(); }

    boolean owns(UUID id) { return claimed.contains(id); }

    @Override
    public void close() {
        pool.shutdownNow();
        pool.close();
    }
}
