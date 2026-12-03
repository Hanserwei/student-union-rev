package com.studentunion.catalog.web;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.catalog.application.CatalogQueries;
import com.studentunion.catalog.application.detail.MemberMediaDescriptor;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.testsupport.ProblemAssertions.expectProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MemberMediaFileController.class)
@Import({WebSliceTestConfig.class, MemberMediaStorage.class})
@ActiveProfiles({"dev", "seed"})
@DisplayName("同源会员图片与范围读取")
class MemberMediaFileWebTests {
    private static final UUID ID = UUID.fromString("50000000-0000-0000-0000-000000000003");
    private static final String BASE = "/api/v1/cities/cd/listings/A01/real-shots/" + ID;
    @Autowired MockMvc mvc;
    @MockitoBean CatalogQueries catalog;

    @Test
    @DisplayName("复制的文件地址在没有会话时仍要求登录")
    void requiresLogin() throws Exception {
        expectProblem(mvc, get(BASE + "/original"), HttpStatus.UNAUTHORIZED, ErrorCode.AUTHENTICATION_REQUIRED);
        verifyNoInteractions(catalog);
    }

    @Test
    @DisplayName("获准读取种子图片时返回真实二进制片段与禁止缓存指令")
    void range() throws Exception {
        given(catalog.requireMemberMedia(new CityCode("cd"), "A01", ID))
                .willReturn(new MemberMediaDescriptor(ID, "IMAGE", true, 0));

        byte[] prefix = mvc.perform(get(BASE + "/original").with(user("member"))
                        .header(HttpHeaders.RANGE, "bytes=0-3"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/png"))
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(prefix).containsExactly((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
    }

    @Test
    @DisplayName("未登记缩略图时强制返回不存在")
    void absentThumbnail() throws Exception {
        given(catalog.requireMemberMedia(new CityCode("cd"), "A01", ID))
                .willReturn(new MemberMediaDescriptor(ID, "IMAGE", false, 0));

        expectProblem(mvc, get(BASE + "/thumbnail").with(user("member")),
                HttpStatus.NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND);
    }
}
