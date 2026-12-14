package com.studentunion.catalog.domain.profile;

import java.util.Objects;
import java.util.UUID;

/**
 * 暂存实拍的归属键。校验与消费必须核对同一对标识，提交者取自服务端任务。
 * @param mediaId 由上传回执分配的暂存实拍标识
 * @param ownerId 任务提交者的站内账号标识
 */
public record StagedMediaClaim(UUID mediaId, UUID ownerId) {
    /** @throws NullPointerException 缺少媒体或提交人标识 */
    public StagedMediaClaim {
        Objects.requireNonNull(mediaId, "暂存实拍标识");
        Objects.requireNonNull(ownerId, "任务提交人");
    }
}
