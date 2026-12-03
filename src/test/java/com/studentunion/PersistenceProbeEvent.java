package com.studentunion;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.shared.domain.DomainEvent;

/**
 * 验证事件序列化及持久化的测试事件，仅包含领域事件契约的基本数据。
 */
record PersistenceProbeEvent(UUID eventId, Instant occurredAt) implements DomainEvent {
}
