package com.studentunion.catalog.web;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.application.CatalogQueries;
import com.studentunion.catalog.application.browse.ListingCardResponse;
import com.studentunion.catalog.application.browse.ListingFilter;
import com.studentunion.catalog.application.browse.ListingFiltersResponse;
import com.studentunion.catalog.application.browse.ListingSearchResponse;
import com.studentunion.catalog.application.browse.ListingSort;
import com.studentunion.catalog.application.browse.ListingSuggestion;
import com.studentunion.catalog.application.detail.LegacyListingResponse;
import com.studentunion.catalog.application.detail.ListingDetailResponse;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.PageParameters;

import static com.studentunion.shared.web.city.CityContextHolder.requireCurrentCity;

/** 匿名车库、搜索和详情使用请求城市作为数据范围。 */
@RestController
@RequestMapping("/api/v1/public/listings")
class PublicListingsController {

    private final CatalogQueries catalog;

    PublicListingsController(CatalogQueries catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    PageResult<ListingCardResponse> listings(@RequestParam(required = false) @Nullable UUID districtId,
            @RequestParam(required = false) @Nullable Set<UUID> tagIds,
            @RequestParam(required = false) @Nullable String quickTagCode,
            @RequestParam(required = false) @Nullable AvailabilityStatus availability,
            @RequestParam(defaultValue = "TIME_DESC") ListingSort sort, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageQuery.DEFAULT_SIZE) int size) {
        if (tagIds != null && (tagIds.isEmpty() || tagIds.stream().anyMatch(Objects::isNull))) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "标签列表不能包含空标识");
        }
        ListingFilter filter = new ListingFilter(districtId, tagIds == null ? Set.of() : tagIds,
                quickTagCode, availability, sort);
        return catalog.listings(requireCurrentCity(), filter, PageParameters.of(page, size));
    }

    @GetMapping("/filters")
    ListingFiltersResponse filters() {
        return catalog.filters(requireCurrentCity());
    }

    @GetMapping("/suggest")
    List<ListingSuggestion> suggest(@RequestParam String q) {
        return catalog.suggest(requireCurrentCity(), q);
    }

    @GetMapping("/search")
    ListingSearchResponse search(@RequestParam String q, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageQuery.DEFAULT_SIZE) int size) {
        return catalog.search(requireCurrentCity(), q, PageParameters.of(page, size));
    }

    @Operation(operationId = "getPublicListing")
    @GetMapping("/{displayCode}")
    ListingDetailResponse detail(@PathVariable String displayCode) {
        return catalog.detail(requireCurrentCity(), displayCode);
    }

    @GetMapping("/legacy/{cityCode}/{displayCode}")
    LegacyListingResponse legacy(@PathVariable String cityCode, @PathVariable String displayCode) {
        CityCode target;
        try {
            target = new CityCode(cityCode);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(ErrorCode.INVALID_CITY_CODE, "历史路径中的城市代码无效");
        }
        return catalog.legacy(requireCurrentCity(), target, displayCode);
    }
}
