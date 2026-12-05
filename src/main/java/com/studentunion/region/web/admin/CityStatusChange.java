package com.studentunion.region.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 启停影响整城公开访问，原因随操作人一并保留。
 *
 * @param enabled 目标启用状态，决定该站点是否对公众和审核员可见
 * @param expectedVersion 读取站点时取得的非负聚合版本，供启停时校验乐观锁
 * @param reason 启停城市的审计原因，须非空白且最多 1000 个字符
 */
record CityStatusChange(
        boolean enabled,
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotBlank @Size(max = 1000) String reason) {
}
