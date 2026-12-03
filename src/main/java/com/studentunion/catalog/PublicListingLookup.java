package com.studentunion.catalog;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 供其他限界上下文确认当前仍可见的档案。调用方显式传入城市以支持非 Web 用例。 */
public interface PublicListingLookup {

    /**
     * 通过当前展示编号读取跨模块可见的最小信息。
     * @throws ResourceNotFoundException 城市未启用或档案未公开、未通过核验
     */
    PublishedListingRef requirePublished(CityCode city, String displayCode);

    /** 按稳定标识查找公开档案。档案不可见或所属城市已停用时返回空。 */
    Optional<PublishedListingRef> findPublishedById(UUID listingId);

    /** 批量返回当前公开可见的卡片，以档案 ID 索引。调用方按收藏或报告的顺序组装分页。 */
    Map<UUID, PublishedListingCardSummary> findPublishedCardsByIds(Collection<UUID> listingIds);
}
