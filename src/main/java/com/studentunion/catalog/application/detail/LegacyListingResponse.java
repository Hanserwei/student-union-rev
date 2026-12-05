package com.studentunion.catalog.application.detail;

/**
 * 历史城市路径解析后的规范编号及同一快照内的公开详情。
 *
 * @param cityCode 由历史路径指定并通过启用检查的目标城市
 * @param canonicalDisplayCode 解析路径编号或别名后得到的当前规范展示编号
 * @param detail 按规范编号读取并通过发布及合规筛选的公开详情
 */
public record LegacyListingResponse(
        String cityCode,
        String canonicalDisplayCode,
        ListingDetailResponse detail) {
}
