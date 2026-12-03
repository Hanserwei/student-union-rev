package com.studentunion.region.infrastructure;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.security.ReviewCityDirectory;

/** 审核工作台与地区选择器共享启用状态。 */
@Component
final class EnabledReviewCities implements ReviewCityDirectory {
    private final RegionQueryPort regions;

    EnabledReviewCities(RegionQueryPort regions) {
        this.regions = regions;
    }

    @Override
    public Set<CityCode> enabledCities() {
        return regions.enabledCities().stream().map(city -> new CityCode(city.cityCode())).collect(Collectors.toUnmodifiableSet());
    }
}
