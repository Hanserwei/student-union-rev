package com.studentunion.media.domain;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;

/**
 * 一次性认领凭据的约束，聚合只接收令牌指纹。
 *
 * @param uploader 上传会员的标识，游客为空
 * @param tokenHash 一次性认领令牌的摘要
 * @param expiresAt 私有资产保留期的 UTC 截止时刻
 * @param city 上传时的城市，认领时须与报告归属匹配
 */
public record EvidenceClaim(
        @Nullable UUID uploader,
        String tokenHash,
        Instant expiresAt,
        CityCode city) {}
