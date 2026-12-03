package com.studentunion.region.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 启停影响整城公开访问，原因随操作人一并保留。 */
record CityStatusChange(boolean enabled, @NotNull @PositiveOrZero Long expectedVersion, @NotBlank @Size(max = 1000) String reason) {
}
