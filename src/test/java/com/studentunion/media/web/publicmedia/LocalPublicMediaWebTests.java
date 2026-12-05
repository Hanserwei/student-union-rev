package com.studentunion.media.web.publicmedia;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.media.PublicObjectStorage;
import com.studentunion.media.PublicObjectUpload;
import com.studentunion.media.infrastructure.publicstorage.PublicStorageAutoConfiguration;
import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.security.RequestAuthenticator;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LocalPublicMediaController.class)
@Import(WebSliceTestConfig.class)
@ImportAutoConfiguration(PublicStorageAutoConfiguration.class)
@DisplayName("本地公开对象只读交付")
class LocalPublicMediaWebTests {
    @TempDir static Path temp;
    @Autowired MockMvc mvc;
    @Autowired PublicObjectStorage storage;
    @MockitoBean RequestAuthenticator authenticator;

    @DynamicPropertySource
    static void publicRoot(DynamicPropertyRegistry registry) {
        registry.add("app.media.public-storage.local-root", () -> temp.resolve("public").toString());
    }

    @Test
    @DisplayName("公开图片可匿名访问，带签名推导的类型、nosniff 和长期缓存")
    void servesImmutableImage() throws Exception {
        String key = "content-cover/2026/12/49fd284d-e077-4440-8f1b-d74937f42448.png";
        byte[] bytes = {(byte) 0x89, 'P', 'N', 'G'};
        String url = storage.put(new PublicObjectUpload(key, "image/png", bytes.length, new ByteArrayInputStream(bytes))).url();

        mvc.perform(get(url).header(CityContextResolver.CITY_HEADER, "INVALID!"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"))
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(content().bytes(bytes));
        verifyNoInteractions(authenticator);
    }

    @Test
    @DisplayName("携带浏览器 Cookie 的 HEAD 请求无需恢复会话或下发 Cookie")
    void cacheableHeadIgnoresSession() throws Exception {
        String key = "content-cover/2026/12/640018a8-31eb-4d7d-a87d-c8955486b7ea.png";
        var upload = new PublicObjectUpload(key, "image/png", 1, new ByteArrayInputStream(new byte[]{1}));
        String url = storage.put(upload).url();

        mvc.perform(head(url).cookie(new Cookie("SU_SESSION", "expired")))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"));
        verifyNoInteractions(authenticator);
    }

    @Test
    @DisplayName("原生视频播放器按 Range 获取同一公开对象的片段")
    void videoRanges() throws Exception {
        String key = "listing-public/2026/12/b0da7492-34fe-429b-a57e-b2a9f6cc659c.mp4";
        byte[] bytes = {0, 1, 2, 3, 4};
        String url = storage.put(new PublicObjectUpload(key, "video/mp4", bytes.length, new ByteArrayInputStream(bytes))).url();

        mvc.perform(get(url).header("Range", "bytes=1-3"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Content-Range", "bytes 1-3/5"))
                .andExpect(content().contentType("video/mp4"))
                .andExpect(content().bytes(new byte[]{1, 2, 3}));
    }

    @Test
    @DisplayName("非公开用途的同形键返回统一的未找到错误")
    void rejectsPrivatePrefix() throws Exception {
        mvc.perform(get(PublicMediaUrl.LOCAL_PATH_PREFIX + "member-gallery/2026/12/49fd284d-e077-4440-8f1b-d74937f42448.png"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }
}
