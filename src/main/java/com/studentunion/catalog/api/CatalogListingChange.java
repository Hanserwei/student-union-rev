package com.studentunion.catalog.api;

import java.util.UUID;

/**
 * 档案状态操作的保存回执，核验结论与发布状态取自同一版本。
 *
 * @param id 操作目标的稳定档案标识
 * @param version 保存后的档案版本，可用于下一次条件写入
 * @param publishStatus 保存后的发布状态编码
 * @param complianceStatus 保存后的核验状态编码
 */
public record CatalogListingChange(
        UUID id,
        long version,
        String publishStatus,
        String complianceStatus) {}
