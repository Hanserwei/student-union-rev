package com.studentunion.catalog.web.review;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.catalog.application.review.ListingReviews;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.shared.security.ReviewCityDirectory;
import com.studentunion.shared.security.ReviewerCityGrantLookup;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.CsrfTestTokens.withToken;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ListingReviewBatchController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class,
        ReviewCityAuthorizer.class})
@DisplayName("档案批量审核的整批预检")
class ListingReviewBatchWebTests {
    private static final UUID REVIEWER = UUID.randomUUID();
    private static final String VERIFY = "/api/v1/review/listings/batch-verify";
    private static final String REVOKE = "/api/v1/review/listings/batch-revoke";

    @Autowired
    MockMvc mvc;
    @Autowired
    JsonMapper json;
    @MockitoBean
    ReviewerCityGrantLookup grants;
    @MockitoBean
    ReviewCityDirectory directory;
    @MockitoBean
    ListingReviews reviews;
    @MockitoBean
    BatchExecutionSupport batches;

    @BeforeEach
    void grantChengdu() {
        when(directory.enabledCities()).thenReturn(Set.of(new CityCode("cd"), new CityCode("cq")));
        when(grants.grantedCities(REVIEWER)).thenReturn(Set.of("cd"));
    }

    @ParameterizedTest
    @ValueSource(strings = {VERIFY, REVOKE})
    @DisplayName("未获请求城市授权时先返回 403，不进入合规判断或单条事务")
    void rejectsUnauthorizedCity(String path) throws Exception {
        ObjectNode body = path.equals(VERIFY)
                ? verification().put("contentLawful", false)
                : selection(2).put("reason", "授权撤回");

        submit(path, "cq", body).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(batches, reviews);
    }

    @ParameterizedTest
    @ValueSource(strings = {"contentLawful", "publicationAuthorized"})
    @DisplayName("任一人工确认为否时整批返回 409，首条事务也不会启动")
    void refusesNegativeFinding(String field) throws Exception {
        submit(VERIFY, "cd", verification().put(field, false))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.detail").value("批量核验须同时确认内容合法与发布授权"));

        verifyNoInteractions(batches, reviews);
    }

    @ParameterizedTest
    @ValueSource(strings = {"contentLawful", "publicationAuthorized"})
    @DisplayName("遗漏任一确认时返回对应字段错误，不默认同意")
    void requiresBothFindings(String field) throws Exception {
        ObjectNode body = verification();
        body.remove(field);

        invalidField(VERIFY, body, field);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 101})
    @DisplayName("勾选数量超出 1–100 时整批拒绝")
    void boundsSelection(int size) throws Exception {
        ObjectNode body = selection(size).put("contentLawful", true).put("publicationAuthorized", true);

        invalidField(VERIFY, body, "items");
    }

    @Test
    @DisplayName("末项版本为负时返回对应字段路径，前面的有效档案也不写入")
    void rejectsInvalidVersionBeforeBatch() throws Exception {
        ObjectNode body = verification();
        body.withArray("items").addObject().put("id", UUID.randomUUID().toString()).put("expectedVersion", -1);

        invalidField(VERIFY, body, "items[2].expectedVersion");
    }

    @Test
    @DisplayName("审核备注超过 500 字时在任何写入前拒绝")
    void limitsNote() throws Exception {
        invalidField(VERIFY, verification().put("note", "字".repeat(501)), "note");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 501})
    @DisplayName("撤销理由为空、全为空白或超过 500 字时整批拒绝")
    void requiresReason(int length) throws Exception {
        String reason = length == 1 ? " " : "字".repeat(length);

        invalidField(REVOKE, selection(2).put("reason", reason), "reason");
    }

    private ObjectNode verification() {
        return selection(2).put("contentLawful", true).put("publicationAuthorized", true);
    }

    private ObjectNode selection(int size) {
        ObjectNode body = json.createObjectNode();
        ArrayNode items = body.putArray("items");
        for (int i = 0; i < size; i++) {
            items.addObject().put("id", UUID.randomUUID().toString()).put("expectedVersion", 0);
        }
        return body;
    }

    private void invalidField(String path, ObjectNode body, String field) throws Exception {
        submit(path, "cd", body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));

        verifyNoInteractions(batches, reviews);
    }

    private ResultActions submit(String path, String city, ObjectNode body) throws Exception {
        return mvc
                .perform(withToken(mvc, post(path)).with(user(REVIEWER.toString()).roles(ActorRole.REVIEWER.roleName()))
                        .header(CityContextResolver.CITY_HEADER, city)
                        .contentType("application/json").content(json.writeValueAsString(body)));
    }
}
