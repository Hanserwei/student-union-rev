package com.studentunion.shared.order;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/** 对同一列表中的一个或多个独立聚合按项指定序号与版本，允许只提交变动项。 */
@Schema(description = "同作用域内需要调整的项。id 不得重复，各项版本和排序在同一事务提交。")
public record OrderRequest(@NotEmpty List<@NotNull @Valid OrderItem> items) {}
