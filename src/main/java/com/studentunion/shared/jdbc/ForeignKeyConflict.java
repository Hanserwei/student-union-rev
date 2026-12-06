package com.studentunion.shared.jdbc;

import java.sql.SQLException;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.ConflictException;

/** 将 PostgreSQL 的外键保护解释为业务冲突，供不能直接查询引用方的模块使用。 */
public final class ForeignKeyConflict {
    private ForeignKeyConflict() {}

    /**
     * 在调用方的事务中执行删除。保留其他数据库错误的原始异常，以便排查。
     * @throws ConflictException PostgreSQL 以 SQLSTATE 23503 拒绝删除
     */
    public static void run(Runnable delete, String detail) {
        try {
            delete.run();
        } catch (RuntimeException failure) {
            // Spring Data JDBC 和 JdbcClient 对同一数据库错误的包装层级不同。
            for (@Nullable Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql && "23503".equals(sql.getSQLState())) {
                    throw new ConflictException(detail);
                }
            }
            throw failure;
        }
    }
}
