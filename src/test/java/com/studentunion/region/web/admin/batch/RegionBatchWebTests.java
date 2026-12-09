package com.studentunion.region.web.admin.batch;

import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;

import com.studentunion.region.application.admin.RegionAdminService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.CsrfTestTokens.withToken;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({CityBatchController.class, DistrictBatchController.class})
@Import({WebSliceTestConfig.class, TestEndpointsController.class, BatchExecutionSupport.class})
@WithMockUser(roles = "ADMIN")
@DisplayName("地区批量写入口的授权和整批预检")
class RegionBatchWebTests {
    private static final String CITIES = "/api/v1/admin/regions/cities/";
    private static final String CITY_STATUS = "{\"enabled\":false,\"items\":[{\"code\":\"cd\",\"expectedVersion\":0}]}";
    @Autowired MockMvc mvc;
    @MockitoBean RegionAdminService regions;
    @MockitoBean PlatformTransactionManager transactions;

    @Test
    @WithAnonymousUser
    @DisplayName("游客携带 CSRF 仍无法批量停用城市")
    void requiresSession() throws Exception {
        mvc.perform(withToken(mvc, post(CITIES + "batch-status")).contentType("application/json").content(CITY_STATUS))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(transactions);
    }

    @Test
    @DisplayName("重复城市编码携带不同版本时仍在首次事务前拒绝")
    void rejectsRepeatedCode() throws Exception {
        String request = """
                {"enabled":true,"items":[{"code":"cd","expectedVersion":0},{"code":"cd","expectedVersion":3}]}
                """;
        mvc.perform(withToken(mvc, post(CITIES + "batch-status")).contentType("application/json").content(request))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BUSINESS_ERROR"));

        verifyNoInteractions(regions, transactions);
    }

    static Stream<Arguments> invalidInputs() {
        return Stream.of(Arguments.of("batch-status", "{\"items\":[{\"code\":\"cd\",\"expectedVersion\":0}]}", "enabled"),
                Arguments.of("batch-status", CITY_STATUS.replace("\"cd\"", "\"CD!\""), "items[0].code"),
                Arguments.of("batch-status", CITY_STATUS.replace("\"code\"", "\"id\""), "items[0].code"),
                Arguments.of("batch-delete", "{\"reason\":\" \",\"items\":[{\"code\":\"cd\",\"expectedVersion\":0}]}", "reason"),
                Arguments.of("cd/districts/batch-create", "{\"items\":[{\"code\":\"east\",\"name\":\" \"}]}", "items[0].name"));
    }

    @ParameterizedTest
    @MethodSource("invalidInputs")
    @DisplayName("缺失状态、错误目标编码和无效创建项产生字段级错误")
    void rejectsInvalidFields(String route, String request, String field) throws Exception {
        mvc.perform(withToken(mvc, post(CITIES + route)).contentType("application/json").content(request))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value(field));

        verifyNoInteractions(regions, transactions);
    }
}
