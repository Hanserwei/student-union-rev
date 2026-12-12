package com.studentunion.report.web;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.report.application.ReportQueries;
import com.studentunion.report.application.ReportSubmissions;
import com.studentunion.report.application.view.PublicReportDetail;
import com.studentunion.report.application.view.PublicReportSummary;
import com.studentunion.report.application.view.PublicVerification;
import com.studentunion.report.application.view.ReportAuthor;
import com.studentunion.report.application.view.ReportListing;
import com.studentunion.report.application.view.SubmissionReceipt;
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.report.domain.review.ReviewStatus;
import com.studentunion.report.web.json.ReportJsonConfiguration;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.ProblemAssertions.expectProblem;
import static com.studentunion.shared.web.testsupport.WebSliceTestConfig.NOW;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({PublicReportsController.class, PersonalReportsController.class})
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class,
        ReportJsonConfiguration.class})
@DisplayName("报告公开阅读、提交和个人报告契约")
class ReportPublicAndSubmissionWebTests {
    private static final CityCode CD = new CityCode("cd");
    private static final String LIST = "/api/v1/public/listings/A1/reports";
    private static final UUID ID = UUID.randomUUID();
    private static final CurrentUser MEMBER = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.MEMBER));
    private static final String EXPERIENCE = "预约体验顺利，现场信息与说明一致。";
    private static final PageQuery PAGE = PageQuery.of(0);

    @Autowired
    MockMvc mvc;
    @MockitoBean
    ReportSubmissions submissions;
    @MockitoBean
    ReportQueries browse;

    @Nested
    @DisplayName("公开字段")
    class Reading {
        @Test
        @DisplayName("年龄段为选填文本，表单提供回填建议和凭证上限")
        void optionalAgeSuggestions() throws Exception {
            mvc.perform(get("/api/v1/public/reports/form-options"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.ageBrackets", contains("24岁及以下", "25-34", "35-44", "45+")))
                    .andExpect(jsonPath("$.fields[1].name").value("ageBracket"))
                    .andExpect(jsonPath("$.fields[1].inputType").value("text"))
                    .andExpect(jsonPath("$.fields[1].required").value(false))
                    .andExpect(jsonPath("$.fields[1].maxLength").value(80))
                    .andExpect(jsonPath("$.maxEvidenceCount").value(9))
                    .andExpect(jsonPath("$.fields[0].required").value(true))
                    .andExpect(jsonPath("$.fields[0].minLength").value(10))
                    .andExpect(jsonPath("$.fields[3].name").value("weightLabel"))
                    .andExpect(jsonPath("$.valueRatingLabels", hasSize(5)))
                    .andExpect(jsonPath("$.recommendationRatingLabels", hasSize(5)));
        }

        @Test
        @DisplayName("公开列表匿名报告完全省略作者键")
        void anonymousSummary() throws Exception {
            PublicReportSummary summary = new PublicReportSummary(ID, true, false, NOW, 3, 4, EXPERIENCE, true, null);
            given(browse.list(CD, "A1", PAGE)).willReturn(new PageResult<>(List.of(summary), PAGE, 1));

            mvc.perform(get(LIST)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].pinned").value(true))
                    .andExpect(jsonPath("$.items[0].author").doesNotHaveJsonPath())
                    .andExpect(jsonPath("$.items[0].authorUserId").doesNotHaveJsonPath());
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("公开详情按匿名设置省略或白名单展示作者")
        void publicDetail(boolean anonymous) throws Exception {
            ReportAuthor author = anonymous ? null : new ReportAuthor("青松", "https://images.example.org/a");
            PublicReportDetail detail = new PublicReportDetail(ID, new ReportListing("cd", "A1", "示例", null), true,
                    true,
                    NOW, 3, 4, EXPERIENCE, null, "25-34", null, null, List.of(), anonymous, author, null,
                    new PublicVerification(NOW, "平台审核"));
            given(browse.detail(CD, ID)).willReturn(detail);

            mvc.perform(get("/api/v1/public/reports/{id}", ID)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.experienceText").value(EXPERIENCE))
                    .andExpect(jsonPath("$.listing.displayCode").value("A1"))
                    .andExpect(anonymous
                            ? jsonPath("$.author").doesNotHaveJsonPath()
                            : jsonPath("$.author.displayName").value("青松"))
                    .andExpect(jsonPath("$.author.userId").doesNotHaveJsonPath())
                    .andExpect(jsonPath("$.author.username").doesNotHaveJsonPath())
                    .andExpect(jsonPath("$.evidences").doesNotHaveJsonPath())
                    .andExpect(jsonPath("$.rejectionReason").doesNotHaveJsonPath());
        }
    }

    @Nested
    @DisplayName("报告提交")
    class Submission {
        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("游客与会员均可省略年龄段提交待审报告，奖励资格仅授予会员")
        void submit(boolean loggedIn) throws Exception {
            ReportContent content = new ReportContent(EXPERIENCE, 4, 5, null, null, null, null, List.of(), null);
            given(submissions.submit(CD, "A1", loggedIn ? MEMBER : CurrentUser.guest(), false, content, List.of()))
                    .willReturn(new SubmissionReceipt(ID, "A1", ReviewStatus.PENDING_REVIEW, loggedIn, 0, NOW));
            Cookie token = CsrfTestTokens.issue(mvc);
            MockHttpServletRequestBuilder request = post(LIST).cookie(token)
                    .header(CsrfTestTokens.HEADER_NAME, token.getValue())
                    .contentType(MediaType.APPLICATION_JSON).content("""
                            {"experienceText":"预约体验顺利，现场信息与说明一致。","valueRating":4,"recommendationRating":5}
                            """);
            if (loggedIn) {
                request.with(user(MEMBER.principalId()).roles(ActorRole.MEMBER.roleName()));
            }

            mvc.perform(request).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.reportId").value(ID.toString()))
                    .andExpect(jsonPath("$.rewardEligible").value(loggedIn))
                    .andExpect(jsonPath("$.reviewStatus").value("PENDING_REVIEW"));
        }

        @Test
        @DisplayName("空表单按统一字段校验拒绝")
        void rejectsEmpty() throws Exception {
            Cookie token = CsrfTestTokens.issue(mvc);

            expectProblem(mvc, post(LIST).cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue())
                    .contentType(MediaType.APPLICATION_JSON).content("{}"), HttpStatus.BAD_REQUEST,
                    ErrorCode.VALIDATION_FAILED);
        }

        @Test
        @DisplayName("游客写操作同样要求 SPA CSRF 令牌")
        void csrf() throws Exception {
            expectProblem(mvc, post(LIST).contentType(MediaType.APPLICATION_JSON).content("{}"),
                    HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN);
        }
    }

    @Nested
    @DisplayName("本人报告")
    class MyReports {
        @Test
        @DisplayName("游客访问本人报告返回 401")
        void guest() throws Exception {
            expectProblem(mvc, get("/api/v1/me/reports"), HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED);
        }

        @Test
        @DisplayName("会员无报告时获取标准空页")
        void member() throws Exception {
            given(browse.mine(MEMBER, PAGE)).willReturn(new PageResult<>(List.of(), PAGE, 0));

            mvc.perform(get("/api/v1/me/reports").with(user(MEMBER.principalId()).roles(ActorRole.MEMBER.roleName())))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0))
                    .andExpect(jsonPath("$.items").isEmpty());
        }
    }
}
