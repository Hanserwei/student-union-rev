package com.studentunion.media.domain;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.Repository;

/** 凭证聚合的保存与排他认领边界。 */
public interface MediaAssetRepository extends Repository<MediaAsset, UUID> {

    /** 第一次保存插入审计记录，后续保存检查聚合版本。 */
    MediaAsset save(MediaAsset asset);

    /** 为同一令牌的并发提交串行化认领。调用方按资产标识固定顺序取得行锁。 */
    @Query("SELECT * FROM media_asset WHERE id = :id FOR UPDATE")
    Optional<MediaAsset> lockById(UUID id);
}
