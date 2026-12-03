package com.studentunion.identity.web.admin;

import java.util.Set;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 空集合表示撤销动态分城，缺少字段视为无效请求。 */
record ReviewCityReplacement(@NotNull Set<@NotNull @Pattern(regexp = "[a-z0-9]{1,16}") String> cityCodes,
        @NotBlank @Size(max = 500) String reason) {}
