package com.studentunion.catalog.web.admin.collection;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.catalog.application.admin.collection.CollectionAdministration;
import com.studentunion.catalog.application.admin.collection.CollectionPresentation;
import com.studentunion.catalog.application.admin.collection.CollectionRevision;
import com.studentunion.catalog.domain.collection.RuleMode;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminCollectionsController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("专区运营角色、城市与版本契约")
class CollectionAdminWebTests {
    private static final String API = "/api/v1/admin/collections";
    private static final UUID ADMIN = UUID.randomUUID();
    private static final String EDIT = """
            {"cityCode":"cq","slug":"guide","title":"场地指引","ruleMode":"MANUAL"}
            """;

    @Autowired
    MockMvc mvc;
    @MockitoBean
    CollectionAdministration collections;

    @Test
    @DisplayName("省略城市查询参数时返回全站分页，即使浏览器选中了某个站点")
    void global() throws Exception {
        PageQuery page = PageQuery.of(0);
        given(collections.list(null, null, page)).willReturn(new PageResult<>(List.of(), page, 0));

        mvc.perform(get(API).with(user(ADMIN.toString()).roles(ActorRole.ADMIN.roleName()))
                .header(CityContextResolver.CITY_HEADER, "cq"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @ParameterizedTest
    @CsvSource({"ADMIN,201", "REVIEWER,403", "MEMBER,403", "GUEST,401"})
    @DisplayName("携带 CSRF 的创建请求仅允许管理员，写入城市来自请求体")
    void create(ActorRole role, int code) throws Exception {
        Cookie token = CsrfTestTokens.issue(mvc);
        MockHttpServletRequestBuilder request = post(API).cookie(token)
                .header(CsrfTestTokens.HEADER_NAME, token.getValue())
                .header(CityContextResolver.CITY_HEADER, "cd").contentType(MediaType.APPLICATION_JSON).content(EDIT);
        if (role != ActorRole.GUEST) {
            request.with(user(ADMIN.toString()).roles(role.roleName()));
        }

        mvc.perform(request).andExpect(status().is(code));
        if (role == ActorRole.ADMIN) {
            CollectionRevision revision = CollectionRevision.from("cq",
                    new CollectionPresentation("guide", "场地指引", null, null, null), RuleMode.MANUAL, null, null);
            then(collections).should().create(revision, null,
                    new CurrentUser(ADMIN.toString(), Set.of(ActorRole.ADMIN)));
        }
    }

    @Test
    @DisplayName("整包替换遗漏版本时返回 400")
    void missingVersion() throws Exception {
        Cookie token = CsrfTestTokens.issue(mvc);
        mvc.perform(put(API + "/{id}", UUID.randomUUID()).with(user(ADMIN.toString()).roles(ActorRole.ADMIN.roleName()))
                .cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(EDIT))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("缺少 CSRF 时拒绝专区发布")
    void csrf() throws Exception {
        mvc.perform(post(API + "/{id}/publish", UUID.randomUUID())
                .with(user(ADMIN.toString()).roles(ActorRole.ADMIN.roleName()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("删除使用请求体中的城市和版本，忽略管理端站点头")
    void deleteInExplicitCity() throws Exception {
        UUID id = UUID.randomUUID();
        Cookie token = CsrfTestTokens.issue(mvc);

        mvc.perform(delete(API + "/{id}", id).with(user(ADMIN.toString()).roles("ADMIN"))
                .cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue())
                .header(CityContextResolver.CITY_HEADER, "cd").contentType(MediaType.APPLICATION_JSON)
                .content("""
                                {"expectedVersion":2,"cityCode":"cq","reason":"重复专区"}
                                """))
                .andExpect(status().isNoContent());

        then(collections).should().delete(id, 2, new CityCode("cq"), "重复专区",
                new CurrentUser(ADMIN.toString(), Set.of(ActorRole.ADMIN)));
    }
}
