package com.studentunion.catalog.web;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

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
import com.studentunion.region.DistrictSummary;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.ProblemAssertions.expectProblem;
import static com.studentunion.shared.web.testsupport.WebSliceTestConfig.NOW;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PublicListingsController.class)
@Import(WebSliceTestConfig.class)
@DisplayName("车库公开浏览契约")
class CatalogPublicWebTests {

    private static final String BASE = "/api/v1/public/listings";
    private static final CityCode CD = new CityCode("cd");
    private static final DistrictSummary DISTRICT = new DistrictSummary(UUID.randomUUID(), "jj", "锦江区");

    @Autowired
    MockMvc mvc;
    @MockitoBean
    CatalogQueries catalog;

    @Test
    @DisplayName("行政区、跨组多选、快捷入口、营业状态及排序一起传入查询")
    void bindsGarageFilter() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        ListingFilter filter = new ListingFilter(DISTRICT.id(), Set.of(first, second), "low-price",
                AvailabilityStatus.OPEN, ListingSort.PRICE_ASC);
        PageQuery page = PageQuery.of(2, 5);
        given(catalog.listings(CD, filter, page)).willReturn(new PageResult<>(List.of(), page, 9));

        mvc.perform(get(BASE).param("districtId", DISTRICT.id().toString())
                .param("tagIds", first.toString(), second.toString()).param("quickTagCode", "low-price")
                .param("availability", "OPEN").param("sort", "PRICE_ASC").param("page", "2").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query.page").value(2))
                .andExpect(jsonPath("$.totalElements").value(9));
    }

    @ParameterizedTest
    @CsvSource({
            "size,0,每页条数必须在 1 至 100 之间",
            "size,101,每页条数必须在 1 至 100 之间",
            "page,-1,页码不能小于 0",
            "page,501,分页偏移量不能超过 10000"
    })
    @DisplayName("超出分页边界返回统一校验错误")
    void rejectsPagination(String parameter, String value, String detail) throws Exception {
        expectProblem(mvc, get(BASE).param(parameter, value), HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED)
                .andExpect(jsonPath("$.detail").value(detail));
    }

    @ParameterizedTest
    @CsvSource({"sort,RANDOM", "availability,UNRECOGNIZED"})
    @DisplayName("未知枚举值返回 HTTP 400")
    void rejectsUnknownEnum(String parameter, String value) throws Exception {
        expectProblem(mvc, get(BASE).param(parameter, value), HttpStatus.BAD_REQUEST, ErrorCode.REQUEST_REJECTED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ",", "10000000-0000-0000-0000-000000000001,"})
    @DisplayName("显式传入空标签标识按无效筛选处理")
    void rejectsEmptyTag(String tags) throws Exception {
        expectProblem(mvc, get(BASE).param("tagIds", tags), HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED);
    }

    @Test
    @DisplayName("筛选面板序列化当前可选地址与快捷标签")
    void filterOptions() throws Exception {
        given(catalog.filters(CD)).willReturn(new ListingFiltersResponse(List.of(DISTRICT), List.of(), List.of()));

        mvc.perform(get(BASE + "/filters")).andExpect(status().isOk())
                .andExpect(jsonPath("$.districts[0].name").value("锦江区"))
                .andExpect(jsonPath("$.quickTags").isEmpty());
    }

    @Test
    @DisplayName("候选提供可直接导航的展示编号")
    void suggestions() throws Exception {
        given(catalog.suggest(CD, "A")).willReturn(List.of(
                new ListingSuggestion("A01", "春", "锦江区", "广场", AvailabilityStatus.RESTING)));

        mvc.perform(get(BASE + "/suggest").param("q", "A")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].displayCode").value("A01"))
                .andExpect(jsonPath("$[0].availabilityStatus").value("RESTING"));
    }

    @Test
    @DisplayName("搜索结果包含规范化关键词和命中总数")
    void search() throws Exception {
        PageQuery page = PageQuery.of(0);
        PageResult<ListingCardResponse> results = new PageResult<>(List.of(), page, 0);
        given(catalog.search(CD, " A ", page)).willReturn(new ListingSearchResponse("A", results));

        mvc.perform(get(BASE + "/search").param("q", " A ")).andExpect(status().isOk())
                .andExpect(jsonPath("$.keyword").value("A"))
                .andExpect(jsonPath("$.results.totalElements").value(0));
    }

    @Test
    @DisplayName("公开详情提供已授权的展示字段及会员实拍计数")
    void detail() throws Exception {
        given(catalog.detail(CD, "A01")).willReturn(profile());

        mvc.perform(get(BASE + "/A01")).andExpect(status().isOk())
                .andExpect(jsonPath("$.district.name").value("锦江区"))
                .andExpect(jsonPath("$.realShotCount").value(3))
                .andExpect(jsonPath("$.media").isEmpty());
    }

    @Test
    @DisplayName("未核验档案与不存在档案共用 404 契约")
    void invisibleDetail() throws Exception {
        given(catalog.detail(CD, "X")).willThrow(new ResourceNotFoundException("当前城市中无此公开档案"));

        expectProblem(mvc, get(BASE + "/X"), HttpStatus.NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    @DisplayName("历史链接保留目标城市并返回规范展示编号")
    void legacy() throws Exception {
        given(catalog.legacy(CD, new CityCode("cq"), "old"))
                .willReturn(new LegacyListingResponse("cq", "A01", profile()));

        mvc.perform(get(BASE + "/legacy/cq/old")).andExpect(status().isOk())
                .andExpect(jsonPath("$.cityCode").value("cq"))
                .andExpect(jsonPath("$.canonicalDisplayCode").value("A01"))
                .andExpect(jsonPath("$.detail.displayCode").value("A01"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"A+B", "A@B", "中文e\u0301"})
    @DisplayName("旧编号中的加号、@ 和 Unicode 组合字符可按原值路由")
    void legacyRoutePreservesCode(String oldCode) throws Exception {
        given(catalog.legacy(CD, CD, oldCode)).willReturn(new LegacyListingResponse("cd", "A01", profile()));

        mvc.perform(get(BASE + "/legacy/cd/{displayCode}", oldCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canonicalDisplayCode").value("A01"));
    }

    private static ListingDetailResponse profile() {
        return new ListingDetailResponse(UUID.randomUUID(), "A01", "春", DISTRICT, "广场", AvailabilityStatus.OPEN,
                true, "简介", 30, "导览", null, NOW, List.of(), List.of(), List.of(), List.of(), 3, null, null, null, null);
    }
}
