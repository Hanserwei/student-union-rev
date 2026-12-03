package com.studentunion.catalog.web;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.catalog.application.CatalogQueries;
import com.studentunion.catalog.application.detail.MemberMediaDescriptor;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.ProblemAssertions.expectProblem;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MemberRealShotsController.class)
@Import(WebSliceTestConfig.class)
@DisplayName("会员实拍访问边界")
class CatalogRealShotsSecurityWebTests {

    private static final String SHOTS = "/api/v1/listings/A01/real-shots";
    private static final CityCode CD = new CityCode("cd");
    @Autowired MockMvc mvc;
    @MockitoBean CatalogQueries catalog;

    @Test
    @DisplayName("游客在查询资源存在性之前收到 401")
    void guest() throws Exception {
        expectProblem(mvc, get(SHOTS), HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED);
        verifyNoInteractions(catalog);
    }

    @Test
    @DisplayName("已认证会员可读取档案实拍地址")
    void member() throws Exception {
        UUID id = UUID.randomUUID();
        given(catalog.realShots(CD, "A01")).willReturn(List.of(
                new MemberMediaDescriptor(id, "IMAGE", false, 0)));

        mvc.perform(get(SHOTS).with(user("test").roles(ActorRole.MEMBER.roleName()))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].url").value("/api/v1/cities/cd/listings/A01/real-shots/" + id + "/original"));
    }

    @Test
    @DisplayName("档案暂无实拍时会员获得空列表")
    void noShots() throws Exception {
        given(catalog.realShots(CD, "A01")).willReturn(List.of());

        mvc.perform(get(SHOTS).with(user("test").roles(ActorRole.MEMBER.roleName()))).andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }
}
