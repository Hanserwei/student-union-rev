package com.studentunion.shared.domain;

/**
 * 聚合根与实体的强类型标识契约，通过标识关联不同聚合。
 *
 * @param <T> 底层标识的值类型
 */
public interface EntityId<T> {

    /**
     * 返回可用于持久化或公开契约的底层标识。
     *
     * @return 非空且遵守具体标识类型不变式的值
     */
    T value();
}
