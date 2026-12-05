package com.studentunion.media.web.admin;

import java.util.Arrays;
import java.util.HexFormat;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.studentunion.media.PublicObjectStorage;
import com.studentunion.media.PublicObjectUpload;
import com.studentunion.media.StoredPublicObject;
import com.studentunion.media.application.publicmedia.PublicMediaUploadAudit;
import com.studentunion.media.application.publicmedia.PublicMediaUploadService;
import com.studentunion.media.application.publicmedia.PublicStorageProperties;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.error.ServiceUnavailableException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = PublicMediaUploadController.class, properties = "app.media.public-storage.image-max-size=32B")
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class,
        PublicMediaUploadService.class, PublicMediaUploadAudit.class})
@EnableConfigurationProperties(PublicStorageProperties.class)
@DisplayName("公开媒体上传、格式校验与失败补偿")
class PublicMediaUploadWebTests {
    private static final byte[] PNG = HexFormat.of().parseHex("89504e470d0a1a0a");
    private static final byte[] MP4 = HexFormat.of().parseHex("000000106674797069736f6d00000000");

    @Autowired MockMvc mvc;
    @MockitoBean PublicObjectStorage storage;
    @MockitoBean AdminAuditRecorder audit;

    @Test
    @DisplayName("管理员可以在建档前上传图片，默认档案用途，忽略原始扩展名和城市头")
    void uploadsImageBeforeListingExists() throws Exception {
        when(storage.put(any())).thenAnswer(call -> stored(call.getArgument(0)));
        MockMultipartHttpServletRequestBuilder request = upload("IMAGE", PNG);
        request.header(CityContextResolver.CITY_HEADER, "invalid city");

        mvc.perform(request).andExpect(status().isCreated())
                .andExpect(jsonPath("$.mediaType").value("IMAGE"))
                .andExpect(jsonPath("$.contentType").value("image/png"))
                .andExpect(jsonPath("$.sizeBytes").value(PNG.length))
                .andExpect(jsonPath("$.uploadedAt").value(WebSliceTestConfig.NOW.toString()))
                .andExpect(jsonPath("$.objectKey").value(startsWith("listing-public/2026/01/")))
                .andExpect(jsonPath("$.url").value(startsWith(PublicMediaUrl.LOCAL_PATH_PREFIX + "listing-public/")))
                .andExpect(jsonPath("$.thumbnailUrl").value(nullValue()))
                .andExpect(jsonPath("$.thumbnailObjectKey").value(nullValue()));
    }

    @Test
    @DisplayName("视频和缩略图按服务端识别出的各自格式返回独立的公开地址")
    void uploadsVideoAndThumbnail() throws Exception {
        when(storage.put(any())).thenAnswer(call -> stored(call.getArgument(0)));
        MockMultipartHttpServletRequestBuilder request = upload("VIDEO", MP4);
        request.param("usage", "CONTENT_COVER");
        request.file("thumbnail", PNG);

        mvc.perform(request).andExpect(status().isCreated())
                .andExpect(jsonPath("$.mediaType").value("VIDEO"))
                .andExpect(jsonPath("$.objectKey").value(startsWith("content-cover/2026/01/")))
                .andExpect(jsonPath("$.contentType").value("video/mp4"))
                .andExpect(jsonPath("$.sizeBytes").value(MP4.length))
                .andExpect(jsonPath("$.url").value(endsWith(".mp4")))
                .andExpect(jsonPath("$.thumbnailUrl").value(endsWith(".png")))
                .andExpect(jsonPath("$.thumbnailObjectKey").value(endsWith(".png")));
    }

    @Test
    @DisplayName("缩略图存储失败返回 503，已写原件随本次操作清理")
    void rollsBackMainObject() throws Exception {
        when(storage.put(any())).thenAnswer(call -> stored(call.getArgument(0)))
                .thenThrow(new ServiceUnavailableException("公开存储暂不可用"));

        mvc.perform(upload("VIDEO", MP4).file("thumbnail", PNG)).andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

        verify(storage).delete(argThat(key -> PublicMediaUrl.isObjectKey(key) && key.endsWith(".mp4")));
        verifyNoInteractions(audit);
    }

    @Test
    @DisplayName("超过公开图片的配置上限返回 413")
    void rejectsOversize() throws Exception {
        mvc.perform(upload("IMAGE", Arrays.copyOf(PNG, 33)))
                .andExpect(status().isContentTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("CONTENT_TOO_LARGE"));

        verifyNoInteractions(storage, audit);
    }

    @Test
    @DisplayName("声明为 JPEG 的伪造文件因缺少真实图片签名而被拒绝")
    void rejectsForgedImage() throws Exception {
        mvc.perform(upload("IMAGE", new byte[16]))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("BUSINESS_ERROR"));

        verifyNoInteractions(storage, audit);
    }

    private MockMultipartHttpServletRequestBuilder upload(String mediaType, byte[] content) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return multipart("/api/v1/admin/media/public")
                .file(new MockMultipartFile("file", "client.jpg", "image/jpeg", content))
                .param("mediaType", mediaType)
                .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .with(user(UUID.randomUUID().toString()).roles(ActorRole.ADMIN.roleName()));
    }

    private StoredPublicObject stored(PublicObjectUpload upload) throws Exception {
        assertThat(upload.content().readAllBytes()).hasSize((int) upload.sizeBytes());
        return new StoredPublicObject(upload.objectKey(), PublicMediaUrl.LOCAL_PATH_PREFIX + upload.objectKey());
    }
}
