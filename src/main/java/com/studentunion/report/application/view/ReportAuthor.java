package com.studentunion.report.application.view;

import org.jspecify.annotations.Nullable;

/** 可公开展示的作者信息。账号标识、登录名和绑定信息在此边界剥离。 */
public record ReportAuthor(String displayName, @Nullable String avatarUrl) {
}
