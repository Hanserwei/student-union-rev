package com.studentunion.region.application;

import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.region.CitySummary;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.ReviewCityAuthorizer;

/** 在同一数据库快照内核对审核授权与站点状态，避免分城调整期间拼接两个时刻的目录。 */
@Service
public class ReviewCitiesQuery {
    private final ReviewCityAuthorizer grants;
    private final RegionQueryPort regions;

    ReviewCitiesQuery(ReviewCityAuthorizer grants, RegionQueryPort regions) {
        this.grants = grants;
        this.regions = regions;
    }

    /** 保留目录按 sortOrder、code 的稳定顺序，无站点分配的审核员得到空列表。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<CitySummary> forReviewer(CurrentUser actor) {
        Set<CityCode> granted = grants.grantedCities(actor);
        return regions.enabledCities().stream().filter(city -> granted.contains(new CityCode(city.cityCode()))).toList();
    }
}
