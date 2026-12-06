package com.studentunion.catalog.web.admin.tag;

import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.catalog.application.admin.tag.TagAdministration;
import com.studentunion.catalog.application.admin.tag.TagFields;
import com.studentunion.catalog.application.admin.tag.TagWriteResult;
import com.studentunion.catalog.infrastructure.admin.tag.AdminTagReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminTagsController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("标签运营接口")
class TagAdminWebTests {
    @Autowired MockMvc mvc;
    @MockitoBean TagAdministration commands;
    @MockitoBean AdminTagReader reads;

    @ParameterizedTest
    @EnumSource(value = ActorRole.class, names = {"MEMBER", "REVIEWER"})
    @DisplayName("分组与标签字典仅对管理员开放")
    void adminOnly(ActorRole role) throws Exception {
        mvc.perform(get("/api/v1/admin/tag-groups").with(user("user").roles(role.roleName())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("新建标签返回可供下一次修改的版本")
    void createTag() throws Exception {
        UUID group = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        Cookie csrf = CsrfTestTokens.issue(mvc);
        given(commands.createTag(any(TagFields.class), any(CurrentUser.class))).willReturn(new TagWriteResult(id, 0));

        mvc.perform(post("/api/v1/admin/tags").with(user("admin").roles(ActorRole.ADMIN.roleName()))
                        .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"groupId":"%s","code":"tour","name":"导览","description":"参观",
                                 "quickFilter":true,"sortOrder":0,"enabled":true}
                                """.formatted(group)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.version").value(0));
    }

    @ParameterizedTest
    @CsvSource({"tags,ADMIN,204", "tags,REVIEWER,403", "tag-groups,ADMIN,204", "tag-groups,MEMBER,403"})
    @DisplayName("标签与分组删除仅允许管理员以有效 CSRF 调用")
    void deleteDictionaryItem(String resource, ActorRole role, int expected) throws Exception {
        Cookie token = CsrfTestTokens.issue(mvc);

        mvc.perform(delete("/api/v1/admin/{resource}/{id}", resource, UUID.randomUUID())
                        .cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue())
                        .with(user("operator").roles(role.roleName())).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"expectedVersion":0,"reason":"清理重复编码"}
                                """))
                .andExpect(status().is(expected));
    }
}
