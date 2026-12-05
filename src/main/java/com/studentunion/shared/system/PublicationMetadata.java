package com.studentunion.shared.system;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.modulith.events.EventPublication.Status;

/**
 * 单个监听器的投递快照。尝试数包含首次投递。
 *
 * @param id 指定事件与监听器组合的一次发布记录 UUID
 * @param listenerId 此次投递应调用的事务事件监听器标识
 * @param eventType 用于识别事件载荷的 Java 类型名
 * @param status 该发布在框架投递生命周期中的当前状态
 * @param publicationDate 框架首次登记此次发布的 UTC 时间
 * @param lastResubmissionDate 框架记录的最近投递时间（UTC），首次登记取发布时间，无时间记录时为空
 * @param completionAttempts 框架已计入的投递次数，初次发布计 1，每次成功认领重投再加 1
 */
public record PublicationMetadata(
        UUID id,
        String listenerId,
        String eventType,
        Status status,
        Instant publicationDate,
        @Nullable Instant lastResubmissionDate,
        int completionAttempts) {}
