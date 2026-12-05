package com.studentunion.catalog.web.admin.listing.state;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.NotBlank;

/**
 * 主动下架保留原因及核验结论。
 *
 * @param reason 管理员主动下架档案的非空白原因，随操作写入审计
 * @param expectedVersion 客户端读取该聚合时取得的非负版本号，用于拒绝覆盖并发修改
 * @param cityCode 可用于核对对象归属的显式城市代码，省略时由路径标识定位对象
 */
public record ListingWithdrawalRequest(
        @NotBlank String reason,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Nullable String cityCode) {
}
