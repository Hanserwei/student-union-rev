package com.studentunion.catalog;

import java.util.UUID;

import com.studentunion.shared.domain.CityCode;

/**
 * 跨模块可引用的已发布且经核验档案标识。业务状态为休息中的档案仍可被引用。
 *
 * @param listingId 档案的稳定标识，展示编号变更后仍指向同一档案
 * @param cityCode 档案所属城市代码，与展示编号共同确定公开导航目标
 * @param displayCode 档案在所属城市当前使用的展示编号，用于生成详情路径
 * @param stageName 档案对外展示的花名
 * @param availabilityStatus 档案的营业状态，与发布和合规核验分别维护
 */
public record PublishedListingRef(
        UUID listingId,
        CityCode cityCode,
        String displayCode,
        String stageName,
        AvailabilityStatus availabilityStatus) {
}
