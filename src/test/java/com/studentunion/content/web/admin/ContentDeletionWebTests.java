package com.studentunion.content.web.admin;

import java.util.UUID;
import java.util.stream.Stream;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.content.application.admin.AnnouncementEditor;
import com.studentunion.content.application.admin.EntertainmentEditor;
import com.studentunion.content.application.admin.FaqEditor;
import com.studentunion.content.application.admin.NoticeEditor;
import com.studentunion.content.infrastructure.admin.AdminAnnouncementReader;
import com.studentunion.content.infrastructure.admin.AdminBulletinReader;
import com.studentunion.content.infrastructure.admin.AdminEntertainmentReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AdminNoticeController.class, AdminFaqController.class, AdminEntertainmentController.class, AdminAnnouncementController.class})
@Import({WebSliceTestConfig.class, TestEndpointsController.class})
@DisplayName("CMS 受控删除的管理员会话、版本与理由")
class ContentDeletionWebTests {
    private static final UUID ID = UUID.randomUUID();
    private static final String VALID = """
            {"expectedVersion":1,"reason":"已过期"}
            """;
    @Autowired MockMvc mvc;
    @MockitoBean AdminAnnouncementReader announcementReader;
    @MockitoBean AdminEntertainmentReader entertainmentReader;
    @MockitoBean AdminBulletinReader bulletinReader;
    @MockitoBean NoticeEditor notices;
    @MockitoBean FaqEditor faqs;
    @MockitoBean EntertainmentEditor entertainments;
    @MockitoBean AnnouncementEditor announcements;

    @ParameterizedTest
    @ValueSource(strings = {"notices", "faqs", "entertainments", "announcements"})
    @DisplayName("管理员成功删除只返回 204 空响应")
    void deleted(String resource) throws Exception {
        mvc.perform(request(resource, ActorRole.ADMIN, VALID))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"notices", "faqs", "entertainments", "announcements"})
    @DisplayName("持令牌的审核员仍无法删除 CMS 内容")
    void forbidden(String resource) throws Exception {
        mvc.perform(request(resource, ActorRole.REVIEWER, VALID)).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    @DisplayName("缺失或非法的理由与版本以字段错误返回，保留原有稿件")
    void invalid(String body, String field) throws Exception {
        mvc.perform(request("notices", ActorRole.ADMIN, body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value(field));

        verifyNoInteractions(notices);
    }

    private static Stream<Arguments> invalidBodies() {
        return Stream.of(Arguments.of("{\"reason\":\"过期\"}", "expectedVersion"),
                Arguments.of("{\"reason\":\"过期\",\"expectedVersion\":-1}", "expectedVersion"),
                Arguments.of("{\"expectedVersion\":0}", "reason"),
                Arguments.of("{\"expectedVersion\":0,\"reason\":\"  \"}", "reason"),
                Arguments.of("{\"expectedVersion\":0,\"reason\":\"" + "长".repeat(501) + "\"}", "reason"));
    }

    @Test
    @DisplayName("缺失的删除目标返回 RFC 9457 资源错误")
    void missing() throws Exception {
        doThrow(new ResourceNotFoundException("通知条不存在")).when(notices).delete(ID, 1, "已过期");

        mvc.perform(request("notices", ActorRole.ADMIN, VALID))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("删除被状态守卫拒绝时返回业务冲突原因")
    void conflict() throws Exception {
        doThrow(new ConflictException("请先下架")).when(faqs).delete(ID, 1, "已过期");

        mvc.perform(request("faqs", ActorRole.ADMIN, VALID))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("请先下架"));
    }

    private MockHttpServletRequestBuilder request(String resource, ActorRole role, String body) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return delete("/api/v1/admin/content/{resource}/{id}", resource, ID).with(user("operator").roles(role.roleName()))
                .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).contentType("application/json").content(body);
    }
}
