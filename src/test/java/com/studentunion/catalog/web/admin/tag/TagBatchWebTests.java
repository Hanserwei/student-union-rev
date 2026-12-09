package com.studentunion.catalog.web.admin.tag;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.catalog.application.admin.tag.TagAdministration;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.CsrfTestTokens.withToken;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TagBatchController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class, BatchExecutionSupport.class})
@WithMockUser(roles = "ADMIN")
@DisplayName("标签批次的操作级预检")
class TagBatchWebTests {
    private static final String TAGS = "/api/v1/admin/tags/";
    private static final String ID = "00000000-0000-0000-0000-000000000001";
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @MockitoBean TagAdministration tags;
    @MockitoBean PlatformTransactionManager transactions;

    @ParameterizedTest
    @ValueSource(strings = {"", "\"enabled\":null,\"quickFilter\":null,"})
    @DisplayName("没有指定任何状态时整批返回 400")
    void requiresChange(String flags) throws Exception {
        String request = "{" + flags + "\"items\":[{\"id\":\"" + ID + "\",\"expectedVersion\":0}]}";

        mvc.perform(withToken(mvc, post(TAGS + "batch-status")).contentType("application/json").content(request))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BUSINESS_ERROR"));

        verifyNoInteractions(tags, transactions);
    }

    @Test
    @DisplayName("相同新编码即使名称不同也在首项事务前拒绝")
    void rejectsRepeatedCode() throws Exception {
        String request = """
                {"groupId":"%s","items":[{"code":"guide","name":"导览"},{"code":"guide","name":"指南"}]}
                """.formatted(ID);
        mvc.perform(withToken(mvc, post(TAGS + "batch-create")).contentType("application/json").content(request))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BUSINESS_ERROR"));

        verifyNoInteractions(tags, transactions);
    }

    @Test
    @DisplayName("五十一个不同的新标签超过创建上限")
    void limitsCreation() throws Exception {
        List<Map<String, String>> items = IntStream.range(0, 51).mapToObj(i -> Map.of("code", "tag" + i, "name", "导览")).toList();
        String request = json.writeValueAsString(Map.of("groupId", ID, "items", items));

        mvc.perform(withToken(mvc, post(TAGS + "batch-create")).contentType("application/json").content(request))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("items"));

        verifyNoInteractions(tags, transactions);
    }
}
