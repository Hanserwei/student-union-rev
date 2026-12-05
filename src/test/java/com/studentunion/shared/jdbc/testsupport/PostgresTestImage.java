package com.studentunion.shared.jdbc.testsupport;

/** 为持久化测试提供统一的 PostgreSQL 镜像。 */
public final class PostgresTestImage {

    /** 与开发 Compose 固定到同一补丁版本，使本地启动和测试使用相同的数据库版本。 */
    public static final String POSTGRES_IMAGE = "postgres:19.0-alpine";

    private PostgresTestImage() {
    }
}
