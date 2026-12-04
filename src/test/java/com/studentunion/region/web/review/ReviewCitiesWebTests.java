package com.studentunion.region.web.review;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.region.CitySummary;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.region.application.ReviewCitiesQuery;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.security.ReviewCityAuthorization;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.shared.security.ReviewCityDirectory;
import com.studentunion.shared.security.ReviewerCityGrantLookup;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = ReviewCitiesController.class, properties =
        "app.review.reviewer-cities[00000000-0000-0000-0000-000000000001][0]=cd")
@EnableConfigurationProperties(ReviewCityAuthorization.class)
@Import({WebSliceTestConfig.class, CurrentUserResolver.class, ReviewCityAuthorizer.class, ReviewCitiesQuery.class})
@DisplayName("审核工作台城市目录")
class ReviewCitiesWebTests {
    private static final String PATH = "/api/v1/review/cities";
    private static final String REVIEWER = "00000000-0000-0000-0000-000000000001";
    @Autowired MockMvc mvc;
    @MockitoBean RegionQueryPort regions;
    @MockitoBean ReviewCityDirectory directory;
    @MockitoBean ReviewerCityGrantLookup dynamic;

    @BeforeEach
    void cities() {
        when(regions.enabledCities()).thenReturn(List.of(new CitySummary("cq", "重庆", "cq.example.org", null),
                new CitySummary("cd", "成都", "cd.example.org", null), new CitySummary("sh", "上海", "sh.example.org", null)));
        when(directory.enabledCities()).thenReturn(Set.of(new CityCode("cq"), new CityCode("cd"), new CityCode("sh")));
    }

    @Test
    @DisplayName("审核员看到静态和动态已启用分城，目录保留站点顺序并忽略残留城市头")
    void reviewerCities() throws Exception {
        when(dynamic.grantedCities(UUID.fromString(REVIEWER))).thenReturn(Set.of("cq", "closed"));

        mvc.perform(get(PATH).header(CITY_HEADER, "invalid!").with(user(REVIEWER).roles(ActorRole.REVIEWER.roleName())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].cityCode").value("cq")).andExpect(jsonPath("$[1].cityCode").value("cd"));
    }

    @Test
    @DisplayName("管理员可选择所有已启用站点")
    void adminCities() throws Exception {
        mvc.perform(get(PATH).with(user("admin").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].cityCode").value("cq")).andExpect(jsonPath("$[1].cityCode").value("cd"))
                .andExpect(jsonPath("$[2].cityCode").value("sh"));
    }

    @Test
    @DisplayName("无分配的审核员可打开空目录")
    void unassigned() throws Exception {
        mvc.perform(get(PATH).with(user(UUID.randomUUID().toString()).roles(ActorRole.REVIEWER.roleName())))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    @DisplayName("普通会员无权查询审核城市")
    void memberForbidden() throws Exception {
        mvc.perform(get(PATH).with(user("member").roles(ActorRole.MEMBER.roleName())))
                .andExpect(status().isForbidden());
    }
}
