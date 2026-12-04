package com.studentunion.media.web;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.media.processing.ReviewPreviewReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReviewPreviewController.class)
@Import({WebSliceTestConfig.class, CurrentUserResolver.class})
@DisplayName("审核凭证显式城市预览")
class ReviewPreviewWebTests {
    private static final String ROUTE = "/api/v1/review/cities/{city}/reports/{report}/evidences/{asset}/content";
    private static final UUID REPORT = UUID.randomUUID();
    private static final UUID ASSET = UUID.randomUUID();
    private static final String ACTOR = UUID.randomUUID().toString();
    private static final CurrentUser REVIEWER = new CurrentUser(ACTOR, Set.of(ActorRole.REVIEWER));
    private static final CityCode CQ = new CityCode("cq");

    @Autowired MockMvc mvc;
    @MockitoBean ReviewPreviewReader reader;

    @Test
    @DisplayName("携带会话的原生图片请求按路径城市取得脱敏预览")
    void servesAuthorizedPreview() throws Exception {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G'};
        when(reader.read(REPORT, ASSET, CQ, REVIEWER)).thenReturn(png);

        mvc.perform(get(ROUTE, "cq", REPORT, ASSET).with(user(ACTOR).roles("REVIEWER")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(png));
    }

    @Test
    @DisplayName("Range 读取同一授权预览的片段，陈旧城市头不会改变目标")
    void servesPreviewRange() throws Exception {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G'};
        when(reader.read(REPORT, ASSET, CQ, REVIEWER)).thenReturn(png);

        mvc.perform(get(ROUTE, "cq", REPORT, ASSET).with(user(ACTOR).roles("REVIEWER"))
                        .header("X-City-Code", "cd").header("Range", "bytes=1-3"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Content-Range", "bytes 1-3/4"))
                .andExpect(content().bytes(new byte[]{'P', 'N', 'G'}));
    }

    @Test
    @DisplayName("缺少路径城市权限返回 403")
    void requiresCityGrant() throws Exception {
        when(reader.read(REPORT, ASSET, CQ, REVIEWER)).thenThrow(new ForbiddenException("无权读取该凭证"));

        mvc.perform(get(ROUTE, "cq", REPORT, ASSET).with(user(ACTOR).roles("REVIEWER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("本城授权不允许查看归属其他城市或报告的凭证")
    void hidesOtherReportEvidence() throws Exception {
        when(reader.read(REPORT, ASSET, CQ, REVIEWER)).thenThrow(new ResourceNotFoundException("审核材料不可读取"));

        mvc.perform(get(ROUTE, "cq", REPORT, ASSET).with(user(ACTOR).roles("REVIEWER")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("非法凭证城市路径返回 INVALID_CITY_CODE")
    void rejectsInvalidCity() throws Exception {
        mvc.perform(get(ROUTE, "BAD!", REPORT, ASSET).with(user(ACTOR).roles("REVIEWER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CITY_CODE"));
        verifyNoInteractions(reader);
    }
}
