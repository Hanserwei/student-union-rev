package com.studentunion.media.application.publicmedia;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.studentunion.shared.domain.PublicMediaUrl;
import com.studentunion.shared.domain.PublicMediaUsage;
import com.studentunion.shared.media.MediaFileFormat;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("公开对象键的 UTC 分区和用途白名单")
class PublicMediaObjectKeysTests {
    @ParameterizedTest
    @EnumSource(PublicMediaUsage.class)
    @DisplayName("同月同用途的请求分配独立 UUID，完整键符合公开路径白名单")
    void generatesUnpredictableKeys(PublicMediaUsage usage) {
        Instant instant = Instant.parse("2026-03-31T23:59:59Z");

        String first = PublicMediaObjectKeys.generate(usage, instant, MediaFileFormat.JPEG);
        String next = PublicMediaObjectKeys.generate(usage, instant, MediaFileFormat.JPEG);

        assertThat(first).startsWith(usage.directory() + "/2026/03/").endsWith(".jpg").isNotEqualTo(next);
        assertThat(PublicMediaUrl.isObjectKey(first)).isTrue();
    }
}
