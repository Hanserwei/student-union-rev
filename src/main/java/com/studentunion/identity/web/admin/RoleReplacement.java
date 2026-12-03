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

/** 一次性完整替换站内授权角色。 */
record RoleReplacement(
        @ArraySchema(schema = @Schema(implementation = String.class, allowableValues = {"MEMBER", "REVIEWER", "ADMIN"}))
        @NotEmpty Set<@NotNull ActorRole> roles, @NotBlank @Size(max = 500) String reason,
        @NotNull @PositiveOrZero Long expectedVersion) {}
