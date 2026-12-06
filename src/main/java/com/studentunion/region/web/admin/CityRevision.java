package com.studentunion.region.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 修改站点资料时携带读取到的版本。
 *
 * @param name 修订后的非空白城市展示名称
 * @param siteDomain 修订后的唯一站点主机名，不能含协议、端口或路径
 * @param supportContactUrl 修订后的公开 HTTPS 客服入口，为空表示清除链接
 * @param sortOrder 城市面板的非负排序值，越小越靠前；省略时保留原值
 * @param expectedVersion 读取站点时取得的非负聚合版本，防止覆盖并发修改
 */
record CityRevision(
        @NotBlank String name,
        @NotBlank String siteDomain,
        @Nullable String supportContactUrl,
        @Nullable @PositiveOrZero Integer sortOrder,
        @NotNull @PositiveOrZero Long expectedVersion) {
}
