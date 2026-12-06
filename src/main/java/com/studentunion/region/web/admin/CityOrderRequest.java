package com.studentunion.region.web.admin;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import com.studentunion.region.application.admin.CityOrderItem;

/** 非空的城市面板排序批次，使用城市代码核对各自的版本。 */
@Schema(description = "需要调整的城市。code 不得重复，各城市按自身的版本更新。")
record CityOrderRequest(@NotEmpty List<@NotNull @Valid CityOrderItem> items) {}
