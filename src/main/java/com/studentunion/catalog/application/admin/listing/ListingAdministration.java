package com.studentunion.catalog.application.admin.listing;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.catalog.application.admin.listing.view.AdminListingDetail;
import com.studentunion.catalog.application.admin.listing.view.AdminListingFilter;
import com.studentunion.catalog.application.admin.listing.view.AdminListingRow;
import com.studentunion.catalog.application.admin.listing.view.AdminListingStats;
import com.studentunion.catalog.application.admin.listing.view.ListingChangeResult;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.infrastructure.admin.listing.AdminListingReader;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ResourceNotFoundException;

import static org.springframework.transaction.annotation.Isolation.REPEATABLE_READ;

/** 档案运营以显式城市创建和修订资料；状态与编号操作使用路径中的唯一档案标识。 */
@Service
@Transactional
public class ListingAdministration {
    private final ListingWorkspace workspace;
    private final RegionQueryPort regions;
    private final AdminListingReader reader;
    private final Clock clock;

    ListingAdministration(ListingWorkspace workspace, RegionQueryPort regions, AdminListingReader reader, Clock clock) {
        this.workspace = workspace;
        this.regions = regions;
        this.reader = reader;
        this.clock = clock;
    }

    /** 按显式筛选取得运营列表，不传城市时覆盖全站。 */
    @Transactional(readOnly = true, isolation = REPEATABLE_READ)
    public PageResult<AdminListingRow> search(AdminListingFilter filter, PageQuery page) {
        return reader.search(filter, page);
    }

    /** 按运营列表的城市范围汇总工作台数据；格式合法且无匹配项的筛选返回零。 */
    @Transactional(readOnly = true)
    public AdminListingStats stats(@Nullable CityCode city) {
        return reader.adminStats(city);
    }

    /** 同一快照内读取档案与全部从属资料。 */
    @Transactional(readOnly = true, isolation = REPEATABLE_READ, noRollbackFor = ResourceNotFoundException.class)
    public AdminListingDetail detail(UUID id, @Nullable CityCode city) {
        return AdminListingDetail.from(workspace.require(id, city));
    }

    /** 创建当前城市的待核验草稿，客户端无法指定核验与发布状态。 */
    public ListingChangeResult create(String displayCode, ListingRevision revision, CurrentUser actor) {
        Listing listing = Listing.draft(revision.city(), displayCode, revision.district(), revision.profile());
        revise(listing, revision);
        return workspace.saveRevision(listing, null, actor, CatalogAudit.LISTING_CREATED, Map.of());
    }

    /** 整包更新保留会员私有素材并使当前公开授权失效。 */
    public ListingChangeResult update(UUID id, long version, ListingRevision revision, CurrentUser actor) {
        Listing listing = workspace.edit(id, revision.city(), version);
        ComplianceStatus previousStatus = listing.complianceStatus();
        revise(listing, revision);
        return workspace.saveRevision(listing, previousStatus, actor, CatalogAudit.LISTING_UPDATED, Map.of());
    }

    private void revise(Listing listing, ListingRevision revision) {
        regions.requireEnabledDistrict(revision.city(), revision.district().value());
        if (!reader.allTagsExist(revision.tagIds())) {
            throw new BusinessException("档案标签不存在");
        }
        listing.reviseProfile(revision.district(), revision.profile());
        listing.replaceOffers(revision.offers());
        listing.replaceContacts(revision.contacts());
        listing.replacePublicMedia(revision.publicMedia());
        listing.replaceTags(revision.tagIds());
    }

    /** 营业状态更新不要求重新核验授权。 */
    public ListingChangeResult availability(UUID id, long version, AvailabilityStatus status, @Nullable CityCode city,
            CurrentUser actor) {
        return change(workspace.edit(id, city, version), actor, CatalogAudit.LISTING_AVAILABILITY_CHANGED, null,
                l -> l.changeAvailability(status));
    }

    /** 改号同时保留旧路径，编号变更触发重审。 */
    public ListingChangeResult rename(UUID id, long version, String code, @Nullable CityCode city, CurrentUser actor) {
        Listing listing = workspace.edit(id, city, version);
        ComplianceStatus previousStatus = listing.complianceStatus();
        listing.rename(code);
        return workspace.saveRevision(listing, previousStatus, actor, CatalogAudit.LISTING_RENAMED, Map.of());
    }

    /** 记录导入或恢复的历史路径。 */
    public ListingChangeResult addAlias(UUID id, long version, String alias, @Nullable CityCode city,
            CurrentUser actor) {
        return change(workspace.edit(id, city, version), actor, CatalogAudit.LISTING_ALIAS_ADDED, null,
                l -> l.rememberLegacyCode(alias));
    }

    /** 删除属于本档案的别名。 */
    public ListingChangeResult removeAlias(UUID id, long version, String alias, @Nullable CityCode city,
            CurrentUser actor) {
        return change(workspace.edit(id, city, version), actor, CatalogAudit.LISTING_ALIAS_REMOVED, null,
                l -> l.forgetLegacyCode(alias));
    }

    /** 使用当前 UTC 时间首次发布或恢复已核验档案。 */
    public ListingChangeResult publish(UUID id, long version, @Nullable CityCode city, CurrentUser actor) {
        return change(workspace.edit(id, city, version), actor, CatalogAudit.LISTING_PUBLISHED, null,
                l -> l.publish(clock.instant()));
    }

    /** 主动下架的原因随发布状态写入审计，核验结论保留。 */
    public ListingChangeResult unpublish(UUID id, long version, String reason, @Nullable CityCode city,
            CurrentUser actor) {
        return change(workspace.edit(id, city, version), actor, CatalogAudit.LISTING_UNPUBLISHED, reason,
                Listing::unpublish);
    }

    private ListingChangeResult change(Listing listing, CurrentUser actor, AuditAction action,
            @Nullable String reason, Consumer<Listing> mutation) {
        mutation.accept(listing);
        return workspace.save(listing, actor, action, reason);
    }
}
