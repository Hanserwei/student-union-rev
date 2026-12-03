package com.studentunion.catalog.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.application.CatalogQueries;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.web.city.CityContextHolder;

/** 使用受认证路由，与公开控制器分离以限制会员媒体 URL 的投影范围。 */
@RestController
class MemberRealShotsController {

    private final CatalogQueries catalog;

    MemberRealShotsController(CatalogQueries catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/api/v1/listings/{displayCode}/real-shots")
    List<MemberRealShotResponse> realShots(@PathVariable String displayCode) {
        CityCode city = CityContextHolder.requireCurrentCity();
        return catalog.realShots(city, displayCode).stream()
                .map(media -> MemberRealShotResponse.from(city, displayCode, media)).toList();
    }
}
