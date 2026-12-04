package com.studentunion.region.web.review;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.region.CitySummary;
import com.studentunion.region.application.ReviewCitiesQuery;
import com.studentunion.shared.security.CurrentUserResolver;

/** 审核员登录后按站点顺序选择工作城市。X-City-Code 不筛选授权目录。 */
@RestController
class ReviewCitiesController {
    private final CurrentUserResolver actors;
    private final ReviewCitiesQuery query;

    ReviewCitiesController(CurrentUserResolver actors, ReviewCitiesQuery query) {
        this.actors = actors;
        this.query = query;
    }

    @GetMapping("/api/v1/review/cities")
    @Operation(operationId = "listReviewCities", description = "返回当前主体获准审核的启用城市，按站点顺序及代码排序。X-City-Code 不参与筛选。")
    List<CitySummary> cities() {
        return query.forReviewer(actors.resolve());
    }
}
