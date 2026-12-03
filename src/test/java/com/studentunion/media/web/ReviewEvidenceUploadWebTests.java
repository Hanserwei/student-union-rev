package com.studentunion.media.web;

import java.io.InputStream;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.studentunion.media.application.MediaProperties;
import com.studentunion.media.application.ReviewEvidenceUpload;
import com.studentunion.media.application.ReviewEvidenceUploads;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = ReviewEvidenceController.class, properties = "app.media.max-file-size=4KB")
@EnableConfigurationProperties(MediaProperties.class)
@Import({WebSliceTestConfig.class, CurrentUserResolver.class, TestEndpointsController.class})
@DisplayName("审核凭证上传 HTTP 契约")
class ReviewEvidenceUploadWebTests {

    private static final String ROUTE = "/api/v1/public/media/review-evidences";
    private static final CityCode CD = new CityCode("cd");

    @Autowired MockMvc mvc;
    @MockitoBean ReviewEvidenceUploads uploads;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("游客与会员上传回执只包含五个白名单字段")
    void receipt(boolean member) throws Exception {
        UUID memberId = UUID.randomUUID();
        CurrentUser actor = member ? new CurrentUser(memberId.toString(), Set.of(ActorRole.MEMBER)) : CurrentUser.guest();
        UUID id = UUID.randomUUID();
        Cookie csrf = CsrfTestTokens.issue(mvc);
        MockMultipartHttpServletRequestBuilder request = multipart(ROUTE);
        try (InputStream image = Objects.requireNonNull(getClass().getResourceAsStream("/media/valid.png"))) {
            MockMultipartFile file = new MockMultipartFile("file", "valid.png", "image/png", image);
            request.file(file).cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue());
            if (member) {
                request.with(user(memberId.toString()).roles(ActorRole.MEMBER.roleName()));
            }
            given(uploads.upload(any(), eq("valid.png"), eq("image/png"), eq(actor), eq(CD)))
                    .willReturn(new ReviewEvidenceUpload(id, "claim", "image/png", file.getSize(), "PENDING"));

            mvc.perform(request)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$", aMapWithSize(5)))
                    .andExpect(jsonPath("$.assetId").value(id.toString()))
                    .andExpect(jsonPath("$.claimToken").value("claim"))
                    .andExpect(jsonPath("$.contentType").value("image/png"))
                    .andExpect(jsonPath("$.sizeBytes").value(file.getSize()))
                    .andExpect(jsonPath("$.processingStatus").value("PENDING"));
        }
    }

    @Test
    @DisplayName("即使上传路由公开，缺少 CSRF 时仍返回 403")
    void requiresCsrf() throws Exception {
        mvc.perform(multipart(ROUTE).file("file", new byte[]{1})).andExpect(status().isForbidden());
        verifyNoInteractions(uploads);
    }

    @Test
    @DisplayName("放宽会员视频的上传总限额后，超出独立凭证限额仍返回 413")
    void evidenceLimit() throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        mvc.perform(multipart(ROUTE).file("file", new byte[4097]).cookie(csrf)
                        .header(CsrfTestTokens.HEADER_NAME, csrf.getValue()))
                .andExpect(status().isContentTooLarge()).andExpect(jsonPath("$.code").value("CONTENT_TOO_LARGE"));
        verifyNoInteractions(uploads);
    }

    @Test
    @DisplayName("无效图像映射为标准 400 业务错误")
    void invalidImage() throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        given(uploads.upload(any(), any(), any(), any(), any()))
                .willThrow(new BusinessException(ErrorCode.VALIDATION_FAILED, "无效的凭证图片"));

        mvc.perform(multipart(ROUTE).file(new MockMultipartFile("file", "invalid.jpg", "image/jpeg", new byte[]{1}))
                .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
}
