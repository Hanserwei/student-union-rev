package com.studentunion.identity.application.profile;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/** 仅向账号本人返回的基础资料。 */
public record AccountSummary(UUID userId, String username, String displayName, @Nullable String avatarUrl) {}
