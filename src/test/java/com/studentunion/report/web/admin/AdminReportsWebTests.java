package com.studentunion.report.web.admin;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.report.application.admin.AdminReportStats;
import com.studentunion.report.application.review.ReviewQueueFilter;
import com.studentunion.report.domain.review.ComplianceStatus;
import com.studentunion.report.infrastructure.ReviewQueueReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminReportsController.class)
@Import(WebSliceTestConfig.class)
@DisplayName("报告运营列表和统计的路由权限与显式范围")
class AdminReportsWebTests {
    private static final String PATH = "/api/v1/admin/reports";
    @Autowired MockMvc mvc;
    @MockitoBean ReviewQueueReader reader;

    @ParameterizedTest
    @CsvSource({"REVIEWER,403", "MEMBER,403", "GUEST,401"})
    @DisplayName("游客、会员和审核员均不能读取全站报告列表")
    void listRole(ActorRole role, int code) throws Exception {
        mvc.perform(asRole(PATH, role)).andExpect(status().is(code));
    }

    @ParameterizedTest
    @CsvSource({"REVIEWER,403", "MEMBER,403", "GUEST,401"})
    @DisplayName("全站审核统计仅对管理员开放")
    void statsRole(ActorRole role, int code) throws Exception {
        mvc.perform(asRole(PATH + "/stats", role)).andExpect(status().is(code));
    }

    @Test
    @DisplayName("请求头中的城市不会缩窄全站统计")
    void globalStatsIgnoreHeader() throws Exception {
        given(reader.stats(null)).willReturn(new AdminReportStats(1, 1, 3, 2, 4, 0));

        mvc.perform(asRole(PATH + "/stats", ActorRole.ADMIN).header(CITY_HEADER, "cq"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedCount").value(3))
                .andExpect(jsonPath("$.rejectedCount").value(4));
    }

    @Test
    @DisplayName("显式城市与分页组合生效，ALL 保留所有审核状态")
    void filterBinding() throws Exception {
        var city = new CityCode("cd");
        UUID listing = UUID.randomUUID();
        var filter = new ReviewQueueFilter(null, ComplianceStatus.REVOKED, listing, true, false);
        PageQuery page = PageQuery.of(1, 3);
        given(reader.adminList(city, filter, page)).willReturn(new PageResult<>(List.of(), page, 0));

        mvc.perform(asRole(PATH, ActorRole.ADMIN).header(CITY_HEADER, "cq")
                        .param("cityCode", "cd").param("reviewStatus", "ALL").param("complianceStatus", "REVOKED")
                        .param("listingId", listing.toString()).param("hasEvidence", "true").param("pinned", "false")
                        .param("page", "1").param("size", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query.page").value(1));

        verify(reader).adminList(city, filter, page);
    }

    private static MockHttpServletRequestBuilder asRole(String path, ActorRole role) {
        MockHttpServletRequestBuilder request = get(path);
        return role == ActorRole.GUEST ? request : request.with(user("test-actor").roles(role.roleName()));
    }
}
