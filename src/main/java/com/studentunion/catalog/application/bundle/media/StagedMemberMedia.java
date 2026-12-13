package com.studentunion.catalog.application.bundle.media;

import java.time.Instant;
import java.util.UUID;

import com.studentunion.catalog.domain.profile.MediaType;

/**
 * 管理员可保存的断点回执，不能据此直接读取文件。
 * @param stagedMediaId 单次认领标识，绑定后沿用为档案媒体标识
 * @param mediaType 根据签名识别的图片或视频
 * @param sha256 原件内容的小写十六进制摘要
 * @param expiresAt 暂存截止 UTC 时刻，到期即不可认领
 */
public record StagedMemberMedia(UUID stagedMediaId, MediaType mediaType, String sha256, Instant expiresAt) {}
