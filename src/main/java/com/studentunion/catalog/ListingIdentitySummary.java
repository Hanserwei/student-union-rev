package com.studentunion.catalog;

import java.util.UUID;

import com.studentunion.shared.domain.CityCode;

/**
 * 档案当前的归属、展示编号及花名，供历史报告在档案下架或复审后继续定位。
 *
 * @param listingId 档案的稳定标识，展示编号变更后仍指向同一档案
 * @param cityCode 档案所属城市代码，与展示编号共同确定公开导航目标
 * @param displayCode 档案在所属城市当前使用的展示编号，用于生成详情路径
 * @param stageName 档案对外展示的花名
 */
public record ListingIdentitySummary(
        UUID listingId,
        CityCode cityCode,
        String displayCode,
        String stageName) {}
