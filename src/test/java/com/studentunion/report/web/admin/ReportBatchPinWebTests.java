package com.studentunion.report.web.admin;

import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import com.studentunion.report.application.admin.ReportPinResult;
import com.studentunion.report.application.admin.ReportPinService;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReportBatchPinController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class, BatchExecutionSupport.class})
@DisplayName("管理端批量调整报告置顶")
class ReportBatchPinWebTests {
    private static final UUID USER = UUID.randomUUID();
    private static final UUID REPORT = UUID.randomUUID();
    private static final String TARGETS = "\"items\":[{\"id\":\"" + REPORT + "\",\"expectedVersion\":4}]";
    @Autowired MockMvc mvc;
    @MockitoBean ReportPinService pins;
    @MockitoBean PlatformTransactionManager transactions;

    @Test
    @DisplayName("显式 false 按正文城市取消置顶，返回单条服务保存的版本")
    void unpins() throws Exception {
        var admin = new CurrentUser(USER.toString(), Set.of(ActorRole.ADMIN));
        when(pins.pin(REPORT, false, 4, "cd", admin)).thenReturn(new ReportPinResult(false, 5));
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        mvc.perform(pin(ActorRole.ADMIN, "{\"pinned\":false,\"cityCode\":\"cd\"," + TARGETS + "}")
                        .header(CityContextResolver.CITY_HEADER, "INVALID"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].version").value(5));
    }

    @Test
    @DisplayName("省略置顶标记时拒绝整批，避免意外批量取消置顶")
    void requiresPinFlag() throws Exception {
        mvc.perform(pin(ActorRole.ADMIN, "{" + TARGETS + "}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("pinned"));

        verifyNoInteractions(pins, transactions);
    }

    @Test
    @DisplayName("审核员访问全站批量置顶返回 403")
    void requiresAdmin() throws Exception {
        mvc.perform(pin(ActorRole.REVIEWER, "{\"pinned\":true," + TARGETS + "}")).andExpect(status().isForbidden());

        verifyNoInteractions(pins, transactions);
    }

    private MockHttpServletRequestBuilder pin(ActorRole role, String body) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return post("/api/v1/admin/reports/batch-pin").with(user(USER.toString()).roles(role.roleName()))
                .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).contentType("application/json").content(body);
    }
}
