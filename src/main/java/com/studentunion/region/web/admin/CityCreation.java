package com.studentunion.region.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

/**
 * 管理员显式指定新建站点编码和初始启用态。
 *
 * @param code 拟登记的新城市代码，限 1–16 个小写 ASCII 字母或数字
 * @param name 新站点的非空白展示名称
 * @param siteDomain 拟分配给该站点的唯一主机名，不能含协议、端口或路径
 * @param supportContactUrl 公开 HTTPS 客服链接，为空表示不配客服入口
 * @param enabled 新建后是否立即启用该站点
 * @param sortOrder 城市面板的非负排序值，越小越靠前；省略时追加到末尾
 * @param expectedVersion 创建时仅接受空值或零，表示客户端预期此站点尚不存在
 */
record CityCreation(
        @NotBlank String code,
        @NotBlank String name,
        @NotBlank String siteDomain,
        @Nullable String supportContactUrl,
        boolean enabled,
        @Nullable @PositiveOrZero Integer sortOrder,
        @Nullable Long expectedVersion) {
}
