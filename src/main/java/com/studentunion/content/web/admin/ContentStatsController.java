package com.studentunion.content.web.admin;

import io.swagger.v3.oas.annotations.Parameter;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.content.application.admin.view.AdminContentStats;
import com.studentunion.content.infrastructure.admin.ContentStatsReader;
import com.studentunion.shared.domain.CityCode;

/** 内容统计按管理员显式选定的站点归集。 */
@RestController
class ContentStatsController {
    private final ContentStatsReader reader;

    ContentStatsController(ContentStatsReader reader) {
        this.reader = reader;
    }

    @GetMapping("/api/v1/admin/content/stats")
    AdminContentStats adminContentStats(
            @Parameter(description = "省略时汇总全站。指定城市时，通知与 FAQ 包含全站条目，公告和娱乐只计该城。")
            @RequestParam(required = false) @Nullable String cityCode) {
        return reader.stats(cityCode == null ? null : new CityCode(cityCode));
    }
}
