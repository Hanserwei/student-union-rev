package com.studentunion.report.application.view;

import org.jspecify.annotations.Nullable;

/**
 * 可公开展示的作者信息。账号标识、登录名和绑定信息在此边界剥离。
 *
 * @param displayName 作者当前的公开昵称，用于具名报告的署名
 * @param avatarUrl 作者获准展示的头像地址，可为 HTTPS 外链或站内头像路径，空值表示未设置
 */
public record ReportAuthor(String displayName, @Nullable String avatarUrl) {
}
