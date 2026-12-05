package com.studentunion.report.web.review;

import java.util.UUID;
import java.util.stream.Stream;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.report.application.ReportReviews;
import com.studentunion.report.application.ReviewReadService;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReviewController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("审核决策必须基于客户端已读取的报告版本")
class ReportReviewDecisionWebTests {
    private static final UUID REPORT = UUID.randomUUID();
    private static final UUID REVIEWER = UUID.randomUUID();
    private static final String APPROVAL_FIELDS = """
            "adultVerified":true,"contentLawful":true,"publicationAuthorized":true,
            "evidenceVerified":false,"authorizedMediaBonus":false,"publicSignatureAuthorized":false
            """;
    private static final String REASON_FIELD = "\"reason\":\"审核依据已变化\"";

    @Autowired MockMvc mvc;
    @MockitoBean ReportReviews reviews;
    @MockitoBean ReviewReadService reads;

    @ParameterizedTest
    @MethodSource("invalidVersions")
    @DisplayName("通过、驳回和撤销均在进入审核事务前拒绝缺失、空或负数版本")
    void invalidVersion(String action, String versionField) throws Exception {
        mvc.perform(decision(action, versionField))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("expectedVersion"));

        verifyNoInteractions(reviews);
    }

    @ParameterizedTest
    @ValueSource(strings = {"approve", "reject", "revoke"})
    @DisplayName("三个决策入口都接受初始版本零")
    void acceptsZero(String action) throws Exception {
        mvc.perform(decision(action, ",\"expectedVersion\":0"))
                .andExpect(status().isNoContent());
    }

    private static Stream<Arguments> invalidVersions() {
        return Stream.of("approve", "reject", "revoke").flatMap(action ->
                Stream.of("", ",\"expectedVersion\":null", ",\"expectedVersion\":-1")
                        .map(field -> Arguments.of(action, field)));
    }

    private MockHttpServletRequestBuilder decision(String action, String versionField) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        String fields = action.equals("approve") ? APPROVAL_FIELDS : REASON_FIELD;
        return post("/api/v1/review/reports/{id}/{action}", REPORT, action)
                .with(user(REVIEWER.toString()).roles(ActorRole.REVIEWER.roleName()))
                .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{" + fields + versionField + "}");
    }
}
