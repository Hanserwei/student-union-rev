package com.studentunion.catalog.web.admin.listing.state;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.NotBlank;

/**
 * 新编号必须能安全用作公开路径段。
 *
 * @param newDisplayCode 改号后的同城展示编号，原编号随聚合登记为别名
 * @param expectedVersion 客户端读取该聚合时取得的非负版本号，用于拒绝覆盖并发修改
 * @param cityCode 可用于核对对象归属的显式城市代码，省略时由路径标识定位对象
 */
public record ListingRenameRequest(
        @NotBlank String newDisplayCode,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Nullable String cityCode) {
}
