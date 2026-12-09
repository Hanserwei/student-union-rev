package com.studentunion.report.web.review;

import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;

import com.studentunion.report.application.ReportReviews;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.shared.security.ReviewCityDirectory;
import com.studentunion.shared.security.ReviewerCityGrantLookup;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReportBatchRejectController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class,
        ReviewCityAuthorizer.class, BatchExecutionSupport.class})
@DisplayName("批量驳回的审核授权与理由")
class ReportBatchRejectWebTests {
    private static final UUID REVIEWER = UUID.randomUUID();
    private static final UUID REPORT = UUID.randomUUID();
    @Autowired MockMvc mvc;
    @MockitoBean ReviewerCityGrantLookup grants;
    @MockitoBean ReviewCityDirectory directory;
    @MockitoBean ReportReviews reviews;
    @MockitoBean PlatformTransactionManager transactions;

    @Test
    @DisplayName("审核员访问未获授权的城市时整批返回 403，未触及任何报告")
    void requiresGrantBeforeBatch() throws Exception {
        when(grants.grantedCities(REVIEWER)).thenReturn(Set.of("cd"));
        when(directory.enabledCities()).thenReturn(Set.of(new CityCode("cd"), new CityCode("cq")));

        mvc.perform(reject("资料待补充").header(CityContextResolver.CITY_HEADER, "cq"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(reviews, transactions);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 501})
    @DisplayName("理由为空、全空白或超过 500 字时返回 reason 字段错误")
    void validatesReason(int length) throws Exception {
        String reason = length == 1 ? " " : "字".repeat(length);
        mvc.perform(reject(reason)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"));

        verifyNoInteractions(reviews, transactions);
    }

    private MockHttpServletRequestBuilder reject(String reason) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return post("/api/v1/review/reports/batch-reject").with(user(REVIEWER.toString()).roles(ActorRole.REVIEWER.roleName()))
                .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue()).contentType("application/json")
                .content("""
                        {"items":[{"id":"%s","expectedVersion":0}],"reason":"%s"}
                        """.formatted(REPORT, reason));
    }
}
