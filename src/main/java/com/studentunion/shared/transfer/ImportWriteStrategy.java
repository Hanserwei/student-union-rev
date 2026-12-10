package com.studentunion.shared.transfer;

/** 发言采样等大批量导入的数据库写入方式。 */
public enum ImportWriteStrategy {
    /** 通过 JDBC 批处理提交参数组。 */
    JDBC_BATCH,
    /** 将同批数据作为 PostgreSQL 类型数组展开并一次写入。 */
    PG_UNNEST
}
