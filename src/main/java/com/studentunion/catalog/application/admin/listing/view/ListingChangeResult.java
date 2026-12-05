package com.studentunion.catalog.application.admin.listing.view;

import java.util.Objects;
import java.util.UUID;

import com.studentunion.catalog.domain.PublishStatus;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.domain.listing.Listing;

/**
 * 每次写入返回已提交的目标版本及其最新的发布和核验状态。
 *
 * @param id 档案的稳定标识，展示编号变更后仍指向同一档案
 * @param version 当前聚合的持久化版本，客户端修订同一对象时以此值校验并发更新
 * @param publishStatus 工作台记录的发布状态，区分草稿、已发布及已撤下
 * @param complianceStatus 档案本版资料的合规核验结论，决定能否发布
 */
public record ListingChangeResult(
        UUID id,
        long version,
        PublishStatus publishStatus,
        ComplianceStatus complianceStatus) {

    /** 从仓储保存后的聚合读取版本，供下一次编辑提交。 */
    public static ListingChangeResult from(Listing listing) {
        return new ListingChangeResult(listing.id(), Objects.requireNonNull(listing.version()), listing.publishStatus(),
                listing.complianceStatus());
    }
}
