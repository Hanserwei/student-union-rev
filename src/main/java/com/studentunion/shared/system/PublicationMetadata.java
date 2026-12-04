package com.studentunion.shared.system;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.modulith.events.EventPublication.Status;

/** 单个监听器的投递快照。尝试数包含首次投递，旧发布记录可缺少上次重投时间。 */
public record PublicationMetadata(UUID id, String listenerId, String eventType, Status status,
        Instant publicationDate, @Nullable Instant lastResubmissionDate, int completionAttempts) {}
