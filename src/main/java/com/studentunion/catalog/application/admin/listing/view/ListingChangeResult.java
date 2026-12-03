package com.studentunion.catalog.application.admin.listing.view;

import java.util.Objects;
import java.util.UUID;

import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.domain.listing.Listing;

/** 每次写入返回已提交的目标版本及其最新的发布和核验状态。 */
public record ListingChangeResult(UUID id, long version, PublishStatus publishStatus, ComplianceStatus complianceStatus) {

    /** 从仓储保存后的聚合读取版本，供下一次编辑提交。 */
    public static ListingChangeResult from(Listing listing) {
        return new ListingChangeResult(listing.id(), Objects.requireNonNull(listing.version()), listing.publishStatus(),
                listing.complianceStatus());
    }
}
