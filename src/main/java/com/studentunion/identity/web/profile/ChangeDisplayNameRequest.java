package com.studentunion.identity.web.profile;

import java.util.Objects;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import com.studentunion.identity.domain.account.DisplayNamePolicy;

/**
 * 修改公开昵称，字段错误使用客户端表单上的 displayName 名称。
 *
 * @param displayName 拟公开展示的新昵称，去除首尾 Unicode 空格后须为 1–32 个码点的单行可见文本
 */
record ChangeDisplayNameRequest(
        @Schema(description = "去除首尾 Unicode 空格后为 1–32 个码点，可重复。支持中文与 emoji，须为单行可见文本。")
        @NotNull(message = DisplayNamePolicy.MESSAGE)
        @Pattern(regexp = DisplayNamePolicy.FORMAT, message = DisplayNamePolicy.MESSAGE)
        String displayName) {
    ChangeDisplayNameRequest {
        displayName = DisplayNamePolicy.trimSpaces(Objects.requireNonNullElse(displayName, ""));
    }
}
