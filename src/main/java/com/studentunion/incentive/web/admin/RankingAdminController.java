package com.studentunion.incentive.web.admin;

import java.time.LocalDate;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.incentive.application.ranking.RankingAdminService;
import com.studentunion.incentive.application.ranking.view.AdminRankingDay;
import com.studentunion.incentive.application.ranking.view.RankingSettlement;
import com.studentunion.shared.web.PageParameters;

/** 发言榜运营使用 UTC 统计日定位读写，不依赖浏览器时区。 */
@RestController
@RequestMapping("/api/v1/admin/incentives/rankings/{statDate}")
class RankingAdminController {
    private final RankingAdminService rankings;

    RankingAdminController(RankingAdminService rankings) { this.rankings = rankings; }

    @GetMapping
    AdminRankingDay day(@PathVariable LocalDate statDate, @RequestParam @Nullable String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return rankings.day(statDate, q, PageParameters.of(page, size));
    }

    @PostMapping("/settle")
    RankingSettlement settleDailyRanking(@PathVariable LocalDate statDate) { return rankings.settle(statDate); }
}
