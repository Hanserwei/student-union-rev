package com.studentunion.region.application.admin;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import com.studentunion.region.CitySummary;
import com.studentunion.region.api.RegionOpsPort;
import com.studentunion.region.api.RegionStatsSnapshot;
import com.studentunion.region.application.ReviewCitiesQuery;
import com.studentunion.region.application.admin.view.AdminRegionStats;
import com.studentunion.region.infrastructure.AdminRegionReader;
import com.studentunion.shared.domain.CurrentUser;

/** 复用地区管理统计与审核城市查询，保留各自的只读事务边界。 */
@Service
class RegionOpsAdapter implements RegionOpsPort {
    private final AdminRegionReader reader;
    private final ReviewCitiesQuery reviewCities;

    RegionOpsAdapter(AdminRegionReader reader, ReviewCitiesQuery reviewCities) {
        this.reader = reader;
        this.reviewCities = reviewCities;
    }

    /** 外部适配层不经过管理端路由，全站统计在此要求管理员权限。 */
    @Override
    @PreAuthorize("hasRole(T(com.studentunion.shared.domain.ActorRole).ADMIN.roleName())")
    public RegionStatsSnapshot stats() {
        AdminRegionStats stats = reader.stats();
        return new RegionStatsSnapshot(
                stats.totalCities(),
                stats.enabledCities(),
                stats.totalDistricts(),
                stats.enabledDistricts());
    }

    /** 审核范围由原查询在同一快照内核对分城和启用状态，并保留站点顺序。 */
    @Override
    public List<CitySummary> reviewCities(CurrentUser actor) {
        return reviewCities.forReviewer(actor);
    }
}
