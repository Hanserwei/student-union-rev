package com.studentunion.shared.transfer;

/** 后台大表白名单投影的 PostgreSQL 读取方式。 */
public enum ExportReadStrategy {
    /** 在独立只读事务内按 fetchSize 拉取同一快照。 */
    CURSOR,
    /** 按不可变时间及 UUID 续读，每页释放数据库连接。 */
    KEYSET
}
