package com.studentunion.catalog.application.admin.listing;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.application.CatalogAudit;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.domain.listing.ListingRepository;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;
import com.studentunion.shared.jdbc.ForeignKeyConflict;

/** 以根行锁固定档案版本和私有媒体清单。报告外键负责保护已引用档案。 */
@Service
public class ListingDeletion {
    private final ListingRepository listings;
    private final MemberMediaStorage storage;
    private final AdminAuditRecorder audit;

    ListingDeletion(ListingRepository listings, MemberMediaStorage storage, AdminAuditRecorder audit) {
        this.listings = listings;
        this.storage = storage;
        this.audit = audit;
    }

    /**
     * 删除草稿或下架档案及其从属记录，仅在事务提交后回收会员文件。
     * @throws ResourceNotFoundException 找不到指定城市的档案
     * @throws com.studentunion.shared.error.ConflictException 档案版本过期、仍在展示或已存在体验报告
     */
    @Transactional
    public void delete(UUID id, long version, @Nullable CityCode city, String reason, CurrentUser actor) {
        Listing listing = listings.findForDeletionById(id)
                .filter(value -> city == null || city.equals(value.cityCode()))
                .orElseThrow(() -> new ResourceNotFoundException("档案不存在"));
        AggregateVersions.require(listing, version);
        listing.publishStatus().requireDeletable("档案");
        List<UUID> mediaIds = listing.media().stream().filter(media -> media.accessLevel() == AccessLevel.MEMBER_ONLY)
                .map(ListingMedia::id).toList();

        ForeignKeyConflict.run(() -> listings.delete(listing), "档案已有关联体验报告，无法删除，请改为下架");
        audit.record(actor, CatalogAudit.LISTING_DELETED, id.toString(), listing.cityCode(), reason,
                Map.of("displayCode", listing.displayCode(), "version", version, "publishStatus",
                        listing.publishStatus()));
        storage.deleteAfterCommit(mediaIds);
    }
}
