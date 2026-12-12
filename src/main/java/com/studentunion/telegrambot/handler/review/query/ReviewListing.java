package com.studentunion.telegrambot.handler.review.query;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.catalog.PublishedListingRef;
import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.catalog.api.CatalogListingSnapshot;
import com.studentunion.shared.domain.CityCode;

/**
 * 本次分城校验后可显示的档案信息。公开引用只能证明当前已核验并公开，不携带管理版本。
 *
 * @param id 档案的稳定标识
 * @param city 本次校验的归属城市
 * @param displayCode 当前展示编号
 * @param stageName 档案花名
 * @param complianceStatus 待核验、已核验或已撤销的状态编码
 * @param version 队列或管理详情中的实际版本，只有公开引用时为空，须在 Web 另行核对
 */
public record ReviewListing(UUID id, CityCode city, String displayCode, String stageName,
        String complianceStatus, @Nullable Long version) {

    static ReviewListing from(CatalogListingBrief item) {
        return new ReviewListing(item.id(), new CityCode(item.cityCode()), item.displayCode(), item.stageName(),
                item.complianceStatus(), item.version());
    }

    static ReviewListing from(CatalogListingSnapshot item) {
        return new ReviewListing(item.id(), new CityCode(item.cityCode()), item.displayCode(), item.stageName(),
                item.complianceStatus(), item.version());
    }

    static ReviewListing from(PublishedListingRef item) {
        return new ReviewListing(item.listingId(), item.cityCode(), item.displayCode(), item.stageName(), "VERIFIED",
                null);
    }
}
