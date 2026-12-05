package com.studentunion.identity.web.admin;

import java.util.Set;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import com.studentunion.shared.domain.ActorRole;

/**
 * 一次性完整替换站内授权角色。
 *
 * @param roles 完整的新角色集合，至少一项，允许 MEMBER、REVIEWER、ADMIN
 * @param reason 变更账号角色的审计原因，必填、非空白，最多 500 个字符
 * @param expectedVersion 读取目标账号时取得的非负版本号，用于乐观锁防止覆盖其他角色修改
 */
record RoleReplacement(
        @ArraySchema(schema = @Schema(implementation = String.class, allowableValues = {"MEMBER", "REVIEWER", "ADMIN"}))
        @NotEmpty
        Set<@NotNull ActorRole> roles,
        @NotBlank @Size(max = 500) String reason,
        @NotNull @PositiveOrZero Long expectedVersion) {}
