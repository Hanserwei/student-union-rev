package com.studentunion.report.application.view;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/** 展示平台核验时间与公开署名，保持内部审核人的账号标识私有。 */
public record PublicVerification(@Nullable Instant verifiedAt, @Nullable String displayLabel) {}
