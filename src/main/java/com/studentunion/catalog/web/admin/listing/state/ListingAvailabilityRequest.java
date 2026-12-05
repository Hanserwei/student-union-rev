package com.studentunion.catalog.web.admin.listing.state;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.PositiveOrZero;

import com.studentunion.catalog.AvailabilityStatus;

/**
 * 快捷开停业保留当前版本的核验资格。
 *
 * @param availabilityStatus 本次要设置的营业状态，单独变更时保留当前资料的核验结论
 * @param expectedVersion 客户端读取该聚合时取得的非负版本号，用于拒绝覆盖并发修改
 * @param cityCode 可用于核对对象归属的显式城市代码，省略时由路径标识定位对象
 */
public record ListingAvailabilityRequest(
        @NotNull AvailabilityStatus availabilityStatus,
        @NotNull @PositiveOrZero Long expectedVersion,
        @Nullable String cityCode) {
}
