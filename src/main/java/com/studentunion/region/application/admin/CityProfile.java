package com.studentunion.region.application.admin;

import org.jspecify.annotations.Nullable;

/**
 * 站点的公开资料，创建与修订使用相同的域名、客服链接和排序约束。
 *
 * @param name 城市的展示名称
 * @param siteDomain 用于城市路由的站点域名
 * @param supportContactUrl 公开客服链接，未配置时为空
 * @param sortOrder 非负展示序号，省略时新建追加、修订保留原序号
 */
public record CityProfile(
        String name,
        String siteDomain,
        @Nullable String supportContactUrl,
        @Nullable Integer sortOrder) {}
