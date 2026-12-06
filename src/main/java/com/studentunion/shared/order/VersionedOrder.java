package com.studentunion.shared.order;

/** 独立聚合的一项排序意图。标识决定写入对象，版本来自管理员看到的列表。 */
public interface VersionedOrder<K> {
    /** 返回同一批次内必须唯一的稳定标识。 */
    K key();

    /** 返回目标展示序号，允许多个对象并列。 */
    int sortOrder();

    /** 返回客户端上次读取的聚合版本。 */
    long expectedVersion();
}
