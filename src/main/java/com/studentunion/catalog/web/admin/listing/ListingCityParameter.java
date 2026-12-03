package com.studentunion.catalog.web.admin.listing;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.BusinessException;

/** 后台 UUID 可单独定位档案；若运营人员同时指明城市，必须将其加入对象查询约束。 */
final class ListingCityParameter {
    private ListingCityParameter() {
    }

    static void requireConsistent(@Nullable String queryCity, @Nullable String bodyCity) {
        if (queryCity != null && bodyCity != null && !queryCity.equals(bodyCity)) {
            throw new BusinessException("查询参数和请求体中的城市不一致");
        }
    }

    static @Nullable CityCode resolve(@Nullable String queryCity, @Nullable String bodyCity) {
        requireConsistent(queryCity, bodyCity);
        @Nullable String explicit = queryCity == null ? bodyCity : queryCity;
        return explicit == null ? null : new CityCode(explicit);
    }
}
