package com.studentunion.shared.jdbc.testsupport;

import java.time.Duration;

import org.springframework.jdbc.core.simple.JdbcClient;

import static org.awaitility.Awaitility.await;

/** 用数据库真实的锁等待作为屏障，不靠线程睡眠猜测另一条连接的读取进度。 */
public final class PostgresReadBarrier {
    private PostgresReadBarrier() {}

    /**
     * 在写事务独占指定表后调用。直到另一条连接开始读取该表，写方才可提交。
     * @param jdbc 写事务使用的客户端
     * @param table 已持有排他锁的表名
     */
    public static void awaitReader(JdbcClient jdbc, String table) {
        await().pollInSameThread().atMost(Duration.ofSeconds(10)).until(() -> jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM pg_locks
                    WHERE relation = CAST(? AS regclass) AND mode = 'AccessShareLock'
                        AND NOT granted AND pg_backend_pid() = ANY(pg_blocking_pids(pid))
                )
                """).param(table).query(Boolean.class).single());
    }
}
