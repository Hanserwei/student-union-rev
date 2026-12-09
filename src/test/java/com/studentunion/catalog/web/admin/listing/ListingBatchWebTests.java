package com.studentunion.catalog.web.admin.listing;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.catalog.application.admin.listing.ListingAdministration;
import com.studentunion.catalog.application.admin.listing.ListingDeletion;
import com.studentunion.catalog.application.admin.listing.ListingRealShots;
import com.studentunion.shared.batch.BatchExecutionSupport;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.CsrfTestTokens.withToken;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({ListingBatchController.class, ListingRealShotsController.class})
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@WithMockUser(roles = "ADMIN")
@DisplayName("档案批量写入的鉴权及正文边界")
class ListingBatchWebTests {
    private static final String LISTINGS = "/api/v1/admin/listings/";
    private static final String ID = "00000000-0000-0000-0000-000000000001";
    private static final String ITEMS = "\"items\":[{\"id\":\"" + ID + "\",\"expectedVersion\":0}]";
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @MockitoBean ListingAdministration listings;
    @MockitoBean ListingDeletion deletion;
    @MockitoBean ListingRealShots shots;
    @MockitoBean BatchExecutionSupport batches;

    @Test
    @DisplayName("管理员缺少 CSRF 时拒绝批量发布")
    void requiresCsrf() throws Exception {
        mvc.perform(post(LISTINGS + "batch-publish").contentType("application/json").content("{" + ITEMS + "}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(batches);
    }

    @Test
    @WithMockUser(roles = "REVIEWER")
    @DisplayName("已认证审核员携带 CSRF 仍无法删除会员实拍")
    void requiresAdmin() throws Exception {
        mvc.perform(withToken(mvc, post(LISTINGS + ID + "/real-shots/batch-delete"))
                        .contentType("application/json").content("{\"expectedVersion\":0,\"mediaIds\":[\"" + ID + "\"]}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(shots);
    }

    static Stream<Arguments> invalidFields() {
        return Stream.of(Arguments.of("batch-availability", "{" + ITEMS + "}", "availabilityStatus"),
                Arguments.of("batch-delete", "{\"reason\":\"  \"," + ITEMS + "}", "reason"),
                Arguments.of("batch-unpublish", "{\"reason\":\"" + "字".repeat(501) + "\"," + ITEMS + "}", "reason"),
                Arguments.of("batch-publish", "{\"cityCode\":\"BAD\"," + ITEMS + "}", "cityCode"),
                Arguments.of(ID + "/real-shots/batch-delete", "{\"mediaIds\":[\"" + ID + "\"]}", "expectedVersion"));
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    @DisplayName("缺少必填字段、理由越界或显式城市非法时返回字段错误")
    void checksFields(String route, String body, String field) throws Exception {
        mvc.perform(withToken(mvc, post(LISTINGS + route)).contentType("application/json").content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));

        verifyNoInteractions(batches, shots);
    }

    @Test
    @DisplayName("一次提交五十一项实拍时拒绝整个请求")
    void checksMediaLimit() throws Exception {
        List<UUID> ids = IntStream.range(0, 51).mapToObj(i -> new UUID(0, i)).toList();
        String body = "{\"expectedVersion\":0,\"mediaIds\":" + json.writeValueAsString(ids) + "}";

        mvc.perform(withToken(mvc, post(LISTINGS + ID + "/real-shots/batch-delete")).contentType("application/json").content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("mediaIds"));

        verifyNoInteractions(shots);
    }
}
