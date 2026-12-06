package com.studentunion.catalog.web.admin.collection;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import com.studentunion.shared.order.OrderItem;

/** 专区只在显式指定的城市内重排，各卡片分别使用上次读取的版本。 */
@Schema(description = "仅调整显式城市中的专区，id 不得重复。")
record CollectionOrderRequest(@NotBlank String cityCode, @NotEmpty List<@NotNull @Valid OrderItem> items) {}
