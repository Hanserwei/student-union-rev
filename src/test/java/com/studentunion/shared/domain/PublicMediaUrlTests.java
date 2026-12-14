package com.studentunion.shared.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.shared.media.PublicMediaUsage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("公开媒体外链与本站对象路径")
class PublicMediaUrlTests {
    private static final String ID = "4c34ac33-7718-4211-af20-44778bc10ef2";

    @Test
    @DisplayName("接受无凭据的 HTTPS CDN 地址并保留原始编码")
    void retainsExternalHttps() {
        String url = "https://cdn.example.org:8443/photo%20album?id=1#preview";

        assertThat(new PublicMediaUrl(url).value()).isEqualTo(url);
    }

    @ParameterizedTest
    @EnumSource(PublicMediaUsage.class)
    @DisplayName("五类运营用途都可生成跨环境使用的本站地址")
    void acceptsManagedUpload(PublicMediaUsage usage) {
        String key = usage.directory() + "/2026/12/" + ID + ".jpg";
        String url = PublicMediaUrl.LOCAL_PATH_PREFIX + key;

        assertThat(PublicMediaUrl.isObjectKey(key)).isTrue();
        assertThat(new PublicMediaUrl(url).value()).isEqualTo(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://cdn.example.org/photo.jpg", "https://name:secret@cdn.example.org",
            "//cdn.example.org/photo.jpg", "/api/v1/admin/media/public", "/api/v1/public/avatars/" + ID,
            "/api/v1/public/media/listing-public/2026/12/" + ID + ".jpg?download",
            "/api/v1/public/media/listing-public/2026/12/" + ID + ".jpg#fragment"})
    @DisplayName("拒绝有凭据的外链、非 HTTPS 外链与白名单以外的相对地址")
    void rejectsInvalidAddress(String value) {
        assertThatIllegalArgumentException().isThrownBy(() -> new PublicMediaUrl(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../listing-public/2026/12/", "listing-public/%2e%2e/12/",
            "listing-public/2026/00/", "listing-public/2026/13/", "member-only/2026/01/",
            "listing-public/2026%2f12/", "listing-public/2026/12//", "listing-public\\2026/12/"})
    @DisplayName("对象键校验禁止歧义目录和非法年月或用途")
    void rejectsInvalidKey(String prefix) {
        String key = prefix + ID + ".png";

        assertThat(PublicMediaUrl.isObjectKey(key)).isFalse();
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new PublicMediaUrl(PublicMediaUrl.LOCAL_PATH_PREFIX + key));
    }

    @ParameterizedTest
    @ValueSource(strings = {"preview.jpg", ID + ".html", ID + ".jpg.png", ID + ".JPG", ID + ".jpg\n"})
    @DisplayName("文件名只接受单个规范 UUID 与媒体扩展名")
    void rejectsInvalidFileName(String name) {
        assertThat(PublicMediaUrl.isObjectKey("listing-public/2026/12/" + name)).isFalse();
    }
}
