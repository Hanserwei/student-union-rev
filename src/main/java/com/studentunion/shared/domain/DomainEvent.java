package com.studentunion.shared.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * 跨模块领域事件的公共契约。事件标识在重放时保持稳定，
 * 消费者可据此实现至少一次交付下的幂等处理。
 */
public interface DomainEvent {

    /**
     * 返回事件首次产生时分配的全局唯一标识。
     *
     * @return 在重复投递时保持不变的事件标识
     */
    UUID eventId();

    /**
     * 返回领域行为实际发生的 UTC 时间。
     *
     * @return 与投递、重试时间独立的事件发生时刻
     */
    Instant occurredAt();
}
