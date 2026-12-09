package com.studentunion.content.web.admin.batch;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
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
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.content.application.admin.AnnouncementEditor;
import com.studentunion.content.application.admin.EntertainmentEditor;
import com.studentunion.content.application.admin.FaqEditor;
import com.studentunion.content.application.admin.NoticeEditor;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({NoticeBatchController.class, AnnouncementBatchController.class, EntertainmentBatchController.class, FaqBatchController.class})
@Import({WebSliceTestConfig.class, TestEndpointsController.class, BatchExecutionSupport.class})
@DisplayName("内容批量写的权限及请求预检")
class ContentBatchWebTests {
    private static final UUID ID = UUID.randomUUID();
    private static final String TARGET = "{\"id\":\"" + ID + "\",\"expectedVersion\":0}";
    private static final String DELETE = "{\"reason\":\"重复录入\",\"items\":[" + TARGET + "]}";
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @MockitoBean NoticeEditor notices;
    @MockitoBean AnnouncementEditor announcements;
    @MockitoBean FaqEditor faqs;
    @MockitoBean EntertainmentEditor entertainments;
    @MockitoBean PlatformTransactionManager transactions;

    @ParameterizedTest
    @ValueSource(strings = {"notices", "announcements", "entertainments", "faqs"})
    @DisplayName("审核员即使携带有效 CSRF 也不能调用管理端批量删除")
    void requiresAdmin(String resource) throws Exception {
        mvc.perform(withToken(resource + "/batch-delete", DELETE).with(user("reviewer").roles(ActorRole.REVIEWER.roleName())))
                .andExpect(status().isForbidden());

        verifyNoInteractions(transactions);
    }

    @Test
    @DisplayName("未登录的调用方携带 CSRF 仍须认证")
    void requiresSession() throws Exception {
        mvc.perform(withToken("notices/batch-delete", DELETE)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("管理员省略 CSRF 时在内容事务前被拒绝")
    void requiresCsrf() throws Exception {
        mvc.perform(post("/api/v1/admin/content/faqs/batch-delete").with(user("admin").roles(ActorRole.ADMIN.roleName()))
                        .contentType("application/json").content(DELETE))
                .andExpect(status().isForbidden());

        verifyNoInteractions(transactions);
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    @DisplayName("缺少操作参数、目标字段或输入格式错误时返回字段级 400")
    void invalidField(String route, String body, String field) throws Exception {
        mvc.perform(withToken(route, body).with(user("admin").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));

        verifyNoInteractions(transactions);
    }

    static Stream<Arguments> invalidFields() {
        String targets = "{\"items\":[" + TARGET + "]}";
        return Stream.of(Arguments.of("notices/batch-status", targets, "enabled"),
                Arguments.of("announcements/batch-pin", targets, "pinned"),
                Arguments.of("entertainments/batch-featured", targets, "featured"),
                Arguments.of("faqs/batch-delete", "{\"reason\":\" \",\"items\":[" + TARGET + "]}", "reason"),
                Arguments.of("faqs/batch-publish", "{}", "items"),
                Arguments.of("faqs/batch-publish", "{\"items\":[{\"expectedVersion\":0}]}", "items[0].id"),
                Arguments.of("faqs/batch-publish", "{\"items\":[{\"id\":\"" + ID + "\"}]}", "items[0].expectedVersion"),
                Arguments.of("faqs/batch-publish", "{\"items\":[" + TARGET.replace(":0", ":-1") + "]}", "items[0].expectedVersion"),
                Arguments.of("faqs/batch-publish", "{\"cityCode\":\"INVALID\",\"items\":[" + TARGET + "]}", "cityCode"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "[null]", "duplicate"})
    @DisplayName("空列表、空项和重复标识由整批预检返回业务错误")
    void rejectsMalformedBatch(String items) throws Exception {
        String array = items.equals("duplicate") ? "[" + TARGET + "," + TARGET + "]" : items;
        mvc.perform(withToken("faqs/batch-publish", "{\"items\":" + array + "}").with(user("admin").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BUSINESS_ERROR"));

        verifyNoInteractions(transactions);
    }

    @Test
    @DisplayName("超过单批上限时直接返回 400，尚未进入任何业务事务")
    void rejectsOversize() throws Exception {
        List<VersionedTarget<UUID>> items = IntStream.range(0, 101)
                .mapToObj(i -> new VersionedTarget<>(new UUID(0, i), 0L)).toList();
        String body = json.writeValueAsString(json.createObjectNode().set("items", json.valueToTree(items)));

        mvc.perform(withToken("faqs/batch-publish", body).with(user("admin").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BUSINESS_ERROR"));

        verifyNoInteractions(transactions);
    }

    private MockHttpServletRequestBuilder withToken(String route, String body) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return post("/api/v1/admin/content/" + route).cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .contentType("application/json").content(body);
    }
}
