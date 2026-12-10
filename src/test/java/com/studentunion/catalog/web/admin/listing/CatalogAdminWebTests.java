package com.studentunion.catalog.web.admin.listing;

import java.util.List;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.studentunion.catalog.application.admin.listing.ListingAdministration;
import com.studentunion.catalog.application.admin.listing.ListingDeletion;
import com.studentunion.catalog.application.admin.listing.ListingRealShots;
import com.studentunion.catalog.application.admin.listing.view.AdminListingFilter;
import com.studentunion.catalog.application.admin.listing.view.RealShotCreated;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AdminListingsController.class, ListingOperationsController.class, ListingRealShotsController.class})
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("档案运营权限、显式城市及 SPA 写入契约")
class CatalogAdminWebTests {
    private static final String LISTINGS = "/api/v1/admin/listings";
    private static final String ID = UUID.randomUUID().toString();
    private static final String TARGET = LISTINGS + "/" + ID;
    private static final String PROFILE = """
            "districtId":"10000000-0000-0000-0000-000000000001","cityCode":"cd",
            "profile":{"stageName":"示例","landmark":"广场","profileSummary":"简介","age":26,
            "serviceDescription":"说明","verifiedBadge":false}
            """;

    @Autowired
    MockMvc mvc;
    @MockitoBean
    ListingAdministration operations;
    @MockitoBean
    ListingRealShots shots;
    @MockitoBean
    ListingDeletion deletion;

    @ParameterizedTest
    @CsvSource({"GUEST,401", "MEMBER,403", "REVIEWER,403", "ADMIN,200"})
    @DisplayName("档案汇总仅向管理员开放")
    void statsPermissions(ActorRole role, int expected) throws Exception {
        MockHttpServletRequestBuilder call = get(LISTINGS + "/stats");
        if (role != ActorRole.GUEST) {
            call.with(user(ID).roles(role.roleName()));
        }

        mvc.perform(call).andExpect(status().is(expected));
    }

    @Test
    @DisplayName("档案统计以显式城市筛选，请求头不改变管理员选择")
    void statsCityFilter() throws Exception {
        mvc.perform(get(LISTINGS + "/stats").param("cityCode", "cd").header(CITY_HEADER, "cq")
                .with(user(ID).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isOk());

        verify(operations).stats(new CityCode("cd"));
    }

    @Test
    @DisplayName("档案统计拒绝格式非法的城市代码")
    void statsRejectInvalidCity() throws Exception {
        mvc.perform(get(LISTINGS + "/stats").param("cityCode", "BAD!")
                .with(user(ID).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"REVIEWER", "MEMBER"})
    @DisplayName("非管理员不能访问运营列表")
    void requiresAdmin(String role) throws Exception {
        mvc.perform(get(LISTINGS).with(user(ID).roles(role))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("隐式城市头不收窄后台全站查询")
    void ignoresCityHeader() throws Exception {
        PageQuery page = PageQuery.of(0);
        when(operations.search(new AdminListingFilter(null, null, null, null, null, null), page))
                .thenReturn(new PageResult<>(List.of(), page, 0));

        mvc.perform(get(LISTINGS).header("X-City-Code", "cq").with(user(ID).roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    static Stream<Arguments> writes() {
        return Stream.of(
                Arguments.of(HttpMethod.POST, LISTINGS, "{\"displayCode\":\"A01\"," + PROFILE + "}", 201),
                Arguments.of(HttpMethod.PUT, TARGET, "{\"expectedVersion\":2," + PROFILE + "}", 200),
                Arguments.of(HttpMethod.PATCH, TARGET + "/availability", """
                        {"expectedVersion":2,"availabilityStatus":"OPEN"}""", 200),
                Arguments.of(HttpMethod.POST, TARGET + "/rename", """
                        {"expectedVersion":2,"newDisplayCode":"B02"}""", 200),
                Arguments.of(HttpMethod.POST, TARGET + "/aliases", """
                        {"expectedVersion":2,"aliasCode":"B01"}""", 200),
                Arguments.of(HttpMethod.DELETE, TARGET, """
                        {"expectedVersion":2,"reason":"清理重复草稿","cityCode":"cd"}""", 204),
                Arguments.of(HttpMethod.DELETE, TARGET + "/aliases/B01?expectedVersion=2", "", 200),
                Arguments.of(HttpMethod.POST, TARGET + "/publish", "{\"expectedVersion\":2}", 200),
                Arguments.of(HttpMethod.POST, TARGET + "/unpublish", """
                        {"expectedVersion":2,"reason":"授权范围调整"}""", 200),
                Arguments.of(HttpMethod.DELETE, TARGET + "/real-shots/" + ID + "?expectedVersion=2", "", 200));
    }

    @ParameterizedTest
    @MethodSource("writes")
    @DisplayName("管理员携带真实 SPA CSRF 可调用各档案变更入口")
    void acceptsVersionedWrites(HttpMethod method, String path, String body, int statusCode) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        mvc.perform(request(method, path).with(user(ID).roles("ADMIN")).cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().is(statusCode));
    }

    @Test
    @DisplayName("新草稿携带已有对象的版本时拒绝创建")
    void createRejectsExistingVersion() throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        String body = "{\"displayCode\":\"B02\",\"expectedVersion\":4," + PROFILE + "}";
        mvc.perform(post(LISTINGS).with(user(ID).roles("ADMIN")).cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("不带 CSRF 的管理员写入被拒绝")
    void requiresSpaCsrf() throws Exception {
        mvc.perform(post(TARGET + "/publish").with(user(ID).roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":2}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("遗漏版本字段不能以零版本静默写入")
    void requiresVersion() throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        mvc.perform(post(TARGET + "/publish").with(user(ID).roles("ADMIN")).cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("实拍上传返回新媒体标识与档案版本")
    void uploadReturnsIdAndVersion() throws Exception {
        UUID mediaId = UUID.randomUUID();
        when(shots.attach(any(), anyLong(),
                argThat(upload -> Integer.valueOf(0).equals(upload.sortOrder()) && upload.thumbnail() == null),
                isNull(), any()))
                .thenReturn(new RealShotCreated(mediaId, 3));
        Cookie csrf = CsrfTestTokens.issue(mvc);

        mvc.perform(
                upload().with(user(ID).roles("ADMIN")).cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.mediaId").value(mediaId.toString()))
                .andExpect(jsonPath("$.version").value(3));
    }

    @Test
    @DisplayName("审核员有合法 CSRF 仍无法上传实拍")
    void reviewerCannotUpload() throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        mvc.perform(upload().with(user(ID).roles("REVIEWER")).cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue()))
                .andExpect(status().isForbidden());
    }

    private MockMultipartHttpServletRequestBuilder upload() {
        return multipart(TARGET + "/real-shots").file(new MockMultipartFile("file", new byte[]{1}))
                .param("expectedVersion", "2").param("sortOrder", "0").param("mediaType", "IMAGE");
    }
}
