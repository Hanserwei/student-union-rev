package com.studentunion.catalog.infrastructure;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.studentunion.region.DistrictSummary;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/**
 * 搜索及候选共用关键词、匹配字段和相关性排序，百分号等字符按普通文本匹配。
 *
 * @param value 已去除首尾空白的检索词，长度为 1 至 80 个 Unicode 码点
 */
public record ListingKeyword(String value) {

    /** 去除首尾空白后须为 1 至 80 个 Unicode 码点，否则返回参数错误。 */
    public ListingKeyword {
        value = value.strip();
        if (value.isEmpty() || value.codePointCount(0, value.length()) > 80) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "关键词须为 1 至 80 个字符");
        }
    }

    CatalogSelection selection(VisibleListings scope) {
        String normalized = value.toLowerCase(Locale.ROOT);
        List<UUID> matchingDistricts = scope.districts().stream()
                .filter(district -> district.name().toLowerCase(Locale.ROOT).contains(normalized))
                .map(DistrictSummary::id)
                .toList();
        String match = """
                 AND (strpos(lower(l.display_code), lower(:keyword)) > 0
                   OR strpos(lower(l.stage_name), lower(:keyword)) > 0
                   OR strpos(lower(l.landmark), lower(:keyword)) > 0
                """;
        Map<String, ?> parameters;
        if (matchingDistricts.isEmpty()) {
            parameters = Map.of("keyword", value);
        } else {
            parameters = Map.of("keyword", value, "matchingDistricts", matchingDistricts);
            match += " OR l.district_id IN (:matchingDistricts)";
        }
        String order = """
                 CASE WHEN lower(l.display_code) = lower(:keyword) THEN 0
                      WHEN starts_with(lower(l.display_code), lower(:keyword)) THEN 1
                      WHEN starts_with(lower(l.stage_name), lower(:keyword)) THEN 2 ELSE 3 END,
                 l.published_at DESC, l.id DESC
                """;
        return new CatalogSelection(match + ")", order, parameters);
    }
}
