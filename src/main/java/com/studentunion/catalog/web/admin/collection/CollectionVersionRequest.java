package com.studentunion.catalog.web.admin.collection;

import org.jspecify.annotations.Nullable;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * 对全站唯一专区标识执行发布变更时必须提供已读版本。
 *
 * @param expectedVersion 客户端读取该聚合时取得的非负版本号，用于拒绝覆盖并发修改
 * @param cityCode 可用于核对对象归属的显式城市代码，省略时由路径标识定位对象
 */
record CollectionVersionRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        @Nullable String cityCode) {
}
