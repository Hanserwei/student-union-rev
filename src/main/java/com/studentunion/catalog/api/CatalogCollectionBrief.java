package com.studentunion.catalog.api;

import java.util.UUID;

/**
 * 专区入口及发布状态摘要，不展开成员档案和选入规则。
 *
 * @param id 专区的稳定标识
 * @param cityCode 专区所属城市代码
 * @param slug 在本城唯一的专区路径段
 * @param title 专区展示标题
 * @param publishStatus 草稿、已发布或已下架的状态编码
 * @param version 专区当前版本，发布或下架时须原样回传
 */
public record CatalogCollectionBrief(
        UUID id,
        String cityCode,
        String slug,
        String title,
        String publishStatus,
        long version) {}
