package com.studentunion.shared.audit;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminAuditController.class)
@Import(WebSliceTestConfig.class)
@DisplayName("不可变后台审计的访问边界")
class AdminAuditWebTests {
    private static final String URL = "/api/v1/admin/audit-logs";
    @Autowired
    MockMvc mvc;
    @MockitoBean
    AdminAuditQueryService audit;

    @Test
    @DisplayName("游客读取全站流水要求认证")
    void needsAuthentication() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @EnumSource(value = ActorRole.class, names = {"MEMBER", "REVIEWER"})
    @DisplayName("会员及审核员没有全站审计权限")
    void forbidsNonAdministrators(ActorRole role) throws Exception {
        mvc.perform(get(URL).with(user("user").roles(role.roleName()))).andExpect(status().isForbidden());
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @EnumSource(value = ActorRole.class, names = {"MEMBER", "REVIEWER"})
    @DisplayName("会员及审核员无法枚举管理操作字典")
    void protectsFacets(ActorRole role) throws Exception {
        mvc.perform(get(URL + "/facets").with(user("operator").roles(role.roleName())))
                .andExpect(status().isForbidden());
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("管理员使用会话即可读取三类筛选值")
    void listsFacets() throws Exception {
        given(audit.facets()).willReturn(new AdminAuditFacets(List.of(AuditSamples.ITEM_DELETED.target().module()),
                List.of(AuditSamples.ITEM_DELETED.code()), List.of(AuditSamples.ITEM_DELETED.target().type())));

        mvc.perform(get(URL + "/facets").with(user("admin").roles(ActorRole.ADMIN.roleName()))
                .header(CityContextResolver.CITY_HEADER, "../"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modules[0]").value(AuditSamples.ITEM_DELETED.target().module()))
                .andExpect(jsonPath("$.actions[0]").value(AuditSamples.ITEM_DELETED.code()))
                .andExpect(jsonPath("$.targetTypes[0]").value(AuditSamples.ITEM_DELETED.target().type()));
    }

    @Test
    @DisplayName("审计时间上下界颠倒时返回 400")
    void rejectsReversedInterval() throws Exception {
        mvc.perform(get(URL).with(user("admin").roles(ActorRole.ADMIN.roleName()))
                .param("from", "2026-12-02T00:00:00Z").param("to", "2026-12-01T00:00:00Z"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("审计查询拒绝无效城市代码")
    void rejectsInvalidCity() throws Exception {
        mvc.perform(get(URL).with(user("admin").roles(ActorRole.ADMIN.roleName())).param("cityCode", "../"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("管理员按显式城市及操作者检索，遗留的非法城市头不影响查询")
    void explicitScope() throws Exception {
        UUID actor = UUID.randomUUID();
        PageQuery page = PageQuery.of(1, 5);
        AdminAuditFilter filter = new AdminAuditFilter(actor, null, null, null, null, "cq", null, null);
        given(audit.search(filter, page)).willReturn(new PageResult<>(List.of(), page, 0));

        mvc.perform(get(URL).with(user("admin").roles(ActorRole.ADMIN.roleName()))
                .header(CityContextResolver.CITY_HEADER, "../cd").param("cityCode", "cq")
                .param("actorUserId", actor.toString()).param("page", "1").param("size", "5"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.query.page").value(1));
    }
}
