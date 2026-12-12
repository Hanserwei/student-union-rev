package com.studentunion.catalog.application.admin.listing;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import com.studentunion.catalog.ListingPendingReviewEvent;
import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.domain.listing.ListingRepository;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;

/** 档案写用例共用的对象范围与持久化边界，调用者在事务中完成领域行为。 */
@Component
public final class ListingWorkspace {
    private final ListingRepository listings;
    private final AdminAuditRecorder audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    ListingWorkspace(ListingRepository listings, AdminAuditRecorder audit, Clock clock,
            ApplicationEventPublisher events) {
        this.listings = listings;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
    }

    /** 运营路径通过唯一标识定位档案，审核路径必须同时限定已获授权的城市。 */
    public Listing require(UUID id, @Nullable CityCode city) {
        return (city == null ? listings.findById(id) : listings.findByIdAndCityCode(id, city))
                .orElseThrow(() -> new ResourceNotFoundException("档案不存在"));
    }

    /** 先验证对象归属，再比较客户端版本，避免向其他城市暴露版本信息。 */
    public Listing edit(UUID id, @Nullable CityCode city, long version) {
        Listing listing = require(id, city);
        AggregateVersions.require(listing, version);
        return listing;
    }

    /** 仅在聚合成功保存后记录操作，二者随外层事务一起提交或回滚。 */
    public ListingChangeResult save(Listing listing, CurrentUser actor, AuditAction action, @Nullable String reason) {
        return save(listing, actor, action, reason, Map.of());
    }

    /**
     * 在保存及审计完成后同事务登记待审通知。新建时原状态为空，已在队列中的档案补充资料不重复通知。
     */
    ListingChangeResult saveRevision(Listing listing, @Nullable ComplianceStatus previousStatus, CurrentUser actor,
            AuditAction action, Map<String, ?> mediaDetails) {
        ListingChangeResult result = save(listing, actor, action, null, mediaDetails);
        if (previousStatus != ComplianceStatus.PENDING && result.complianceStatus() == ComplianceStatus.PENDING) {
            events.publishEvent(new ListingPendingReviewEvent(UUID.randomUUID(), result.id(), listing.cityCode(),
                    listing.displayCode(), listing.profile().stageName(), clock.instant()));
        }
        return result;
    }

    /** 实拍操作可追加稳定标识与排序明细，审计记录器统一核验允许的字段。 */
    ListingChangeResult save(Listing listing, CurrentUser actor, AuditAction action, @Nullable String reason,
            Map<String, ?> mediaDetails) {
        ListingChangeResult result = ListingChangeResult.from(listings.save(listing));
        Map<String, Object> detail = new HashMap<>(mediaDetails);
        detail.put("version", result.version());
        detail.put("publishStatus", result.publishStatus());
        detail.put("complianceStatus", result.complianceStatus());
        detail.put("availabilityStatus", listing.availabilityStatus());
        audit.record(actor, action, listing.id().toString(), listing.cityCode(), reason, detail);
        return result;
    }
}
