package com.studentunion.identity.web;

import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.identity.ProfileAvatarUrl;
import com.studentunion.identity.application.avatar.AccountAvatars;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccountAvatarController.class)
@Import({WebSliceTestConfig.class, CurrentUserResolver.class, TestEndpointsController.class})
@DisplayName("头像请求的认证与缓存")
class AccountAvatarWebTests {
    private static final String UPLOAD = "/api/v1/me/avatar";
    @Autowired MockMvc mvc;
    @MockitoBean AccountAvatars avatars;

    @Test
    @DisplayName("游客即使提供 CSRF 也无法上传头像")
    void guestCannotUpload() throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);

        mvc.perform(multipart(HttpMethod.PUT, UPLOAD).cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue()))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(avatars);
    }

    @Test
    @DisplayName("已登录会员上传必须验证 CSRF")
    void requiresCsrf() throws Exception {
        mvc.perform(multipart(HttpMethod.PUT, UPLOAD).with(user(UUID.randomUUID().toString()).roles(ActorRole.MEMBER.roleName())))
                .andExpect(status().isForbidden());
        verifyNoInteractions(avatars);
    }

    @Test
    @DisplayName("无效图片返回标准字段校验错误且不写入")
    void rejectsInvalidImage() throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        var file = new MockMultipartFile("file", "image.png", "image/png", new byte[0]);

        mvc.perform(multipart(HttpMethod.PUT, UPLOAD).file(file).cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                        .with(user(UUID.randomUUID().toString()).roles(ActorRole.MEMBER.roleName())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verifyNoInteractions(avatars);
    }

    @Test
    @DisplayName("游客可以读取当前头像，响应只包含 PNG 并禁止缓存")
    void servesCurrentPublicPng() throws Exception {
        UUID image = UUID.randomUUID();
        byte[] png = {(byte) 0x89, 'P','N','G'};
        when(avatars.currentImage(image)).thenReturn(png);

        mvc.perform(get(ProfileAvatarUrl.uploaded(image).value()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().bytes(png));
    }
}
