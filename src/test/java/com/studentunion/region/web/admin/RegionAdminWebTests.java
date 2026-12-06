package com.studentunion.region.web.admin;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.region.application.admin.RegionAdminService;
import com.studentunion.region.domain.City;
import com.studentunion.region.domain.CityRepository;
import com.studentunion.region.domain.District;
import com.studentunion.region.domain.DistrictRepository;
import com.studentunion.region.infrastructure.AdminRegionReader;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.order.OrderAllocation;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RegionAdminController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, RegionAdminService.class, CurrentUserResolver.class})
@DisplayName("后台城市与行政区管理")
class RegionAdminWebTests {
    private static final String CITIES = "/api/v1/admin/regions/cities";
    private static final String ADMIN = "00000000-0000-0000-0000-000000000001";
    private static final CityCode CD = new CityCode("cd");

    @Autowired MockMvc mvc;
    @MockitoBean AdminRegionReader reads;
    @MockitoBean AdminAuditRecorder audit;
    @MockitoBean OrderAllocation orders;
    @MockitoBean CityRepository cities;
    @MockitoBean DistrictRepository districts;

    @ParameterizedTest
    @CsvSource({"GUEST,401", "MEMBER,403", "REVIEWER,403", "ADMIN,200"})
    @DisplayName("城市工作台统计仅向管理员开放")
    void statsPermissions(ActorRole role, int expected) throws Exception {
        MockHttpServletRequestBuilder call = get("/api/v1/admin/regions/stats");
        if (role != ActorRole.GUEST) {
            call.with(user(ADMIN).roles(role.roleName()));
        }

        mvc.perform(call).andExpect(status().is(expected));
    }

    @ParameterizedTest
    @CsvSource({"MEMBER,''", "REVIEWER,''", "MEMBER,/cd/districts", "REVIEWER,/cd/districts"})
    @DisplayName("会员和审核员均不能浏览运营目录")
    void rejectsOtherRoles(ActorRole role, String path) throws Exception {
        mvc.perform(get(CITIES + path).with(user(ADMIN).roles(role.roleName())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("游客不能浏览城市配置")
    void rejectsGuest() throws Exception {
        mvc.perform(get(CITIES)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("操作城市只取显式参数，忽略请求中的站点头")
    void usesExplicitFilter() throws Exception {
        mvc.perform(get(CITIES).param("cityCode", "cd").header(CITY_HEADER, "cq")
                        .with(user(ADMIN).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isOk());
        verify(reads).cities(CD);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/cd/districts"})
    @DisplayName("持有效 CSRF 的审核员仍无创建权限")
    void rejectsReviewerWrites(String path) throws Exception {
        mvc.perform(withCsrf(post(CITIES + path), ActorRole.REVIEWER)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("管理员未提交 SPA 令牌时无法创建城市")
    void rejectsMissingCsrf() throws Exception {
        mvc.perform(post(CITIES).with(user(ADMIN).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("创建新站点不能声称已有持久化版本")
    void rejectsCreateWithExistingVersion() throws Exception {
        mvc.perform(withCsrf(post(CITIES), ActorRole.ADMIN).contentType("application/json").content("""
                        {"code":"cd","name":"成都","siteDomain":"cd.example.org","enabled":true,"sortOrder":0,"expectedVersion":7}
                        """))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("缺少 expectedVersion 的站点修订返回 400")
    void requiresVersion() throws Exception {
        mvc.perform(withCsrf(put(CITIES + "/cd"), ActorRole.ADMIN)
                        .contentType("application/json").content("""
                                {"name":"成都站","siteDomain":"cd.example.org","sortOrder":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("存储版本已变化时返回可重试的 409")
    void staleCity() throws Exception {
        City city = new City(CD, "成都", "cd.example.org", null, true, 0);
        ReflectionTestUtils.setField(city, "version", 2L);
        when(cities.findById(CD)).thenReturn(Optional.of(city));

        mvc.perform(withCsrf(put(CITIES + "/cd"), ActorRole.ADMIN)
                        .contentType("application/json").content("""
                                {"name":"成都站","siteDomain":"cd.example.org","sortOrder":0,"expectedVersion":1}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("异城行政区在版本判断之前统一返回 404")
    void deniesCrossCityDistrict() throws Exception {
        UUID id = UUID.randomUUID();
        when(districts.findById(id)).thenReturn(Optional.of(new District(id, new CityCode("cq"), "jb", "江北", true, 0)));

        mvc.perform(withCsrf(put(CITIES + "/cd/districts/{id}", id), ActorRole.ADMIN)
                        .contentType("application/json").content("""
                                {"name":"编辑","enabled":true,"sortOrder":0,"expectedVersion":1}
                                """))
                .andExpect(status().isNotFound());
    }

    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request, ActorRole role) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return request.cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).with(user(ADMIN).roles(role.roleName()));
    }

    static Stream<Arguments> invalidDeletions() {
        return Stream.of(
                Arguments.of("{\"reason\":\"重复站点\"}", "expectedVersion"),
                Arguments.of("{\"expectedVersion\":-1,\"reason\":\"重复站点\"}", "expectedVersion"),
                Arguments.of("{\"expectedVersion\":0,\"reason\":\"  \"}", "reason"),
                Arguments.of("{\"expectedVersion\":0,\"reason\":\"" + "长".repeat(501) + "\"}", "reason"));
    }

    @ParameterizedTest
    @MethodSource("invalidDeletions")
    @DisplayName("删除理由或版本不合法时以字段级错误返回 400")
    void validatesDeleteBody(String body, String field) throws Exception {
        mvc.perform(withCsrf(delete(CITIES + "/cd"), ActorRole.ADMIN)
                        .contentType("application/json").content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
    }

    @Test
    @DisplayName("版本过期的地区删除响应为 409")
    void staleDelete() throws Exception {
        City city = new City(CD, "成都", "cd.example.org", null, false, 0);
        ReflectionTestUtils.setField(city, "version", 2L);
        when(cities.findForDeletionByCode(CD)).thenReturn(Optional.of(city));

        mvc.perform(withCsrf(delete(CITIES + "/cd"), ActorRole.ADMIN).contentType("application/json").content("""
                        {"expectedVersion":1,"reason":"重复站点"}
                        """))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("指定城市下找不到待删除行政区时返回 404")
    void missingDistrictOnDelete() throws Exception {
        mvc.perform(withCsrf(delete(CITIES + "/cd/districts/{id}", UUID.randomUUID()), ActorRole.ADMIN)
                        .contentType("application/json").content("""
                                {"expectedVersion":0,"reason":"重复配置"}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("管理员删除无引用的停用城市后得到空响应")
    void deletesCity() throws Exception {
        City city = new City(CD, "成都", "cd.example.org", null, false, 0);
        ReflectionTestUtils.setField(city, "version", 2L);
        when(cities.findForDeletionByCode(CD)).thenReturn(Optional.of(city));

        mvc.perform(withCsrf(delete(CITIES + "/cd"), ActorRole.ADMIN).contentType("application/json").content("""
                        {"expectedVersion":2,"reason":"重复站点"}
                        """)).andExpect(status().isNoContent());
        verify(cities).delete(city);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{\"items\":[]}", "{\"items\":[null]}",
            "{\"items\":[{\"code\":\"cd\",\"expectedVersion\":0}]}",
            "{\"items\":[{\"code\":\"cd\",\"sortOrder\":0}]}",
            "{\"items\":[{\"code\":\"cd\",\"sortOrder\":-1,\"expectedVersion\":0}]}",
            "{\"items\":[{\"code\":\"cd\",\"sortOrder\":0,\"expectedVersion\":-1}]}"})
    @DisplayName("排序请求必须提供非空批次及每项的非负序号和版本")
    void rejectsIncompleteOrder(String body) throws Exception {
        mvc.perform(withCsrf(patch(CITIES + "/order"), ActorRole.ADMIN).contentType("application/json").content(body))
                .andExpect(status().isBadRequest());
    }
}
