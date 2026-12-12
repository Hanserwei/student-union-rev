package com.studentunion.catalog;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.DomainEvent;

/**
 * 档案首次送审或因修订重新进入待核验队列。通知仅用于定位档案，核验材料须在工作台另行授权读取。
 *
 * @param eventId 本次进入待核验队列的唯一标识，重投时供消费者去重
 * @param listingId 档案的稳定标识，改号后仍可定位
 * @param cityCode 档案所属城市，供通知按审核范围分发
 * @param displayCode 本次送审时的展示编号
 * @param stageName 本次送审资料中的花名
 * @param occurredAt 档案进入待核验队列的 UTC 时刻
 */
public record ListingPendingReviewEvent(
        UUID eventId,
        UUID listingId,
        CityCode cityCode,
        String displayCode,
        String stageName,
        Instant occurredAt) implements DomainEvent {}
