package com.studentunion.shared.order;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * UUID 聚合的条件排序命令，适用于普通展示与公告置顶列表。
 * @param id 列表项标识，同一请求内唯一
 * @param sortOrder 目标序号，越小越靠前
 * @param expectedVersion 读取该项时的聚合版本
 */
public record OrderItem(@NotNull UUID id, @PositiveOrZero int sortOrder, @PositiveOrZero long expectedVersion)
        implements VersionedOrder<UUID> {
    @Override
    public UUID key() {
        return id;
    }
}
