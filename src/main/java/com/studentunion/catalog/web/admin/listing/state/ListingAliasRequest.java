package com.studentunion.catalog.web.admin.listing.state;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.NotBlank;

/**
 * 为历史链接登记单段别名。
 *
 * @param aliasCode 同城档案曾用的单段路径编号，保留原始字符及大小写
 * @param expectedVersion 客户端读取该聚合时取得的非负版本号，用于拒绝覆盖并发修改
 * @param cityCode 可用于核对对象归属的显式城市代码，省略时由路径标识定位对象
 */
public record ListingAliasRequest(
        @NotBlank String aliasCode,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Nullable String cityCode) {
}
