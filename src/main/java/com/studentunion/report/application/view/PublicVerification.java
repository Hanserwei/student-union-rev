package com.studentunion.report.application.view;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * 展示平台核验时间与公开署名，保持内部审核人的账号标识私有。
 *
 * @param verifiedAt 人工核验发生的 UTC 时刻，空值表示没有可展示的核验时间
 * @param displayLabel 审核员获准公开的独立署名，空值表示不展示署名
 */
public record PublicVerification(@Nullable Instant verifiedAt, @Nullable String displayLabel) {}
