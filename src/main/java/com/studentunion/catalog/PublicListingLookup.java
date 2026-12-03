package com.studentunion.catalog;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 供其他限界上下文确认当前仍可见的档案。调用方显式传入城市以支持非 Web 用例。 */
public interface PublicListingLookup {

    /**
     * 通过当前展示编号读取跨模块可见的最小信息。
     * @throws ResourceNotFoundException 城市未启用或档案未公开、未通过核验
     */
    PublishedListingRef requirePublished(CityCode city, String displayCode);
}
