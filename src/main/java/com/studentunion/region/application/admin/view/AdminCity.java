package com.studentunion.region.application.admin.view;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * 站点完整运营资料，行政区数量含已停用记录。
 *
 * @param code 城市站点唯一代码，用于路由和数据归属
 * @param name 后台配置的城市展示名称
 * @param siteDomain 已规范化的站点主机名，在站点间唯一
 * @param supportContactUrl 站点公开的 HTTPS 客服入口，未设置时为空
 * @param enabled 是否允许该站点出现在公开城市目录及审核范围内
 * @param sortOrder 站点运营排序，非负，值越小越靠前
 * @param districtCount 归属该城市的行政区总数，包含停用行政区
 * @param version 读取站点时的聚合版本，更新资料或启停时回传以校验乐观锁
 * @param createdAt 站点创建的 UTC 时间
 * @param modifiedAt 站点最近一次变更的 UTC 时间
 */
public record AdminCity(
        String code,
        String name,
        String siteDomain,
        @Nullable String supportContactUrl,
        boolean enabled,
        int sortOrder,
        long districtCount,
        long version,
        Instant createdAt,
        Instant modifiedAt) {
}
