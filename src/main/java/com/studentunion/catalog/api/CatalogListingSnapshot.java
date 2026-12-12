package com.studentunion.catalog.api;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.AvailabilityStatus;

/**
 * 单份档案的运营快照。实拍仅计数，核验人与素材位置均留在档案模块内。
 *
 * @param id 档案的稳定标识
 * @param cityCode 档案实际所属城市代码
 * @param displayCode 所属城市内的当前展示编号
 * @param stageName 当前档案花名
 * @param availabilityStatus 独立于发布状态的营业标记
 * @param publishStatus 草稿、已发布或已下架的状态编码
 * @param complianceStatus 当前资料的核验状态编码，发布须为 VERIFIED
 * @param realShotCount 当前档案关联的会员实拍数量，未上传时为零
 * @param publishedAt 最近一次发布的 UTC 时刻，从未发布时为空
 * @param version 本次读取的档案版本，后续写操作据此检查并发修改
 */
public record CatalogListingSnapshot(
        UUID id,
        String cityCode,
        String displayCode,
        String stageName,
        AvailabilityStatus availabilityStatus,
        String publishStatus,
        String complianceStatus,
        int realShotCount,
        @Nullable Instant publishedAt,
        long version) {}
