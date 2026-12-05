package com.studentunion.media.web.admin;

import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.studentunion.media.application.publicmedia.PublicMediaUploadService;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PublicMediaUploadController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("公开媒体上传的管理权限与 SPA CSRF")
class PublicMediaAuthorizationWebTests {
    @Autowired MockMvc mvc;
    @MockitoBean PublicMediaUploadService uploads;

    @ParameterizedTest
    @CsvSource({"GUEST,401", "MEMBER,403", "REVIEWER,403"})
    @DisplayName("游客与非管理员即使持有有效 CSRF 也无法写入公开存储")
    void rejectsNonAdmin(ActorRole role, int expectedStatus) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        MockMultipartHttpServletRequestBuilder request = multipart("/api/v1/admin/media/public")
                .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue());
        if (role != ActorRole.GUEST) {
            request.with(user(UUID.randomUUID().toString()).roles(role.roleName()));
        }

        mvc.perform(request).andExpect(status().is(expectedStatus));

        verifyNoInteractions(uploads);
    }

    @Test
    @DisplayName("管理员未回传配对的 CSRF 值时在解析文件前返回 403")
    void requiresCsrf() throws Exception {
        mvc.perform(multipart("/api/v1/admin/media/public").cookie(CsrfTestTokens.issue(mvc))
                        .with(user(UUID.randomUUID().toString()).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isForbidden());

        verifyNoInteractions(uploads);
    }
}
