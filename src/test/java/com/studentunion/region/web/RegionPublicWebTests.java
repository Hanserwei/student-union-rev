package com.studentunion.region.web;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.region.CitySummary;
import com.studentunion.region.DistrictSummary;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.region.application.RegionDirectoryQuery;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static com.studentunion.shared.web.testsupport.ProblemAssertions.expectProblem;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RegionController.class)
@Import({WebSliceTestConfig.class, RegionDirectoryQuery.class})
@DisplayName("地区切换面板")
class RegionPublicWebTests {

    private static final String REGIONS = "/api/v1/public/regions";

    @Autowired MockMvc mvc;
    @MockitoBean RegionQueryPort regions;

    @Test
    @DisplayName("请求城市同时决定当前摘要与列表选中项")
    void marksSelectedCity() throws Exception {
        when(regions.enabledCities()).thenReturn(List.of(
                new CitySummary("cd", "成都站", "cd.example.org", null),
                new CitySummary("cq", "重庆站", "cq.example.org", "https://support.example.org/cq")));

        mvc.perform(get(REGIONS).header(CITY_HEADER, "cq"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentCity.cityCode").value("cq"))
                .andExpect(jsonPath("$.cities[0].current").value(false))
                .andExpect(jsonPath("$.cities[1].current").value(true))
                .andExpect(jsonPath("$.cities[1].supportContactUrl").value("https://support.example.org/cq"));
    }

    @Test
    @DisplayName("当前行政区使用请求头解析出的站点")
    void districtOptions() throws Exception {
        when(regions.enabledDistricts(new CityCode("cq"))).thenReturn(List.of(
                new DistrictSummary(UUID.randomUUID(), "yb", "渝北区")));

        mvc.perform(get(REGIONS + "/current/districts").header(CITY_HEADER, "cq"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("yb"));
    }

    @Test
    @DisplayName("合法但未开放的站点不能回退到默认城市")
    void disabledCity() throws Exception {
        when(regions.enabledCities()).thenReturn(List.of(new CitySummary("cd", "成都站", "cd.example.org", null)));

        expectProblem(mvc, get(REGIONS).header(CITY_HEADER, "cq"), HttpStatus.NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND);
    }
}
