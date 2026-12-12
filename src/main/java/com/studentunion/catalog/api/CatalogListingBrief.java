package com.studentunion.catalog.api;

import java.util.UUID;

import com.studentunion.catalog.AvailabilityStatus;

/**
 * 档案检索与待核验队列共用的状态摘要，不包含联系入口或媒体信息。
 *
 * @param id 档案的稳定标识，改号后保持不变
 * @param cityCode 档案实际所属城市代码
 * @param displayCode 所属城市内的当前展示编号
 * @param stageName 当前档案花名
 * @param availabilityStatus 独立于发布状态的营业标记
 * @param publishStatus 发布状态，取 DRAFT、PUBLISHED 或 UNPUBLISHED
 * @param complianceStatus 当前资料的核验状态，取 PENDING、VERIFIED 或 REVOKED
 * @param version 读取时的档案版本，后续操作须原样回传
 */
public record CatalogListingBrief(
        UUID id,
        String cityCode,
        String displayCode,
        String stageName,
        AvailabilityStatus availabilityStatus,
        String publishStatus,
        String complianceStatus,
        long version) {}
