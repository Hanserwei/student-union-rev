package com.studentunion.identity.web.admin;

import java.util.Set;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 审核城市的全量替换请求，空集合用于撤回该账号的全部分城授权。
 *
 * @param cityCodes 全量替换后的启用城市代码，每项为 1–16 个小写 ASCII 字母或数字，空集合撤回所有分城
 * @param reason 替换分城的审计原因，必填、非空白，最多 500 个字符
 */
record ReviewCityReplacement(
        @NotNull Set<@NotNull @Pattern(regexp = "[a-z0-9]{1,16}") String> cityCodes,
        @NotBlank @Size(max = 500) String reason) {}
