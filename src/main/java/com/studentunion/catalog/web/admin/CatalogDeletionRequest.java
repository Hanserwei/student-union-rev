package com.studentunion.catalog.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * 档案与专区的受控删除，可显式限定城市以核对运营目标。
 * @param expectedVersion 管理员最后读到的对象版本
 * @param reason 随删除事务留存的审计理由
 * @param cityCode 可选目标城市，与对象归属不符时返回 404
 */
public record CatalogDeletionRequest(@NotNull @PositiveOrZero Long expectedVersion,
        @NotBlank @Size(min = 1, max = 500) String reason, @Nullable String cityCode) {
}
