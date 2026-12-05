package com.studentunion;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.shared.domain.DomainEvent;

/**
 * 验证事件序列化及持久化的测试事件，仅包含领域事件契约的基本数据。
 *
 * @param eventId 用于比对持久化前后事件身份的唯一标识
 * @param occurredAt 测试事件产生的 UTC 时刻，用于核对反序列化结果
 */
record PersistenceProbeEvent(UUID eventId, Instant occurredAt) implements DomainEvent {
}
