package com.studentunion.media.application;

import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.unit.DataSize;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("未绑定上传使用独立正数保留期")
class MediaPropertiesTests {
    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    @DisplayName("零和负数孤立保留期均在应用启动时被拒绝")
    void rejectsNonPositive(long seconds) {
        assertThatIllegalArgumentException().isThrownBy(() -> properties(Duration.ofSeconds(seconds)));
    }

    @Test
    @DisplayName("孤立保留期允许独立配置为一个正数")
    void acceptsPositive() {
        assertThat(properties(Duration.ofSeconds(1)).orphanRetention()).isEqualTo(Duration.ofSeconds(1));
    }

    private static MediaProperties properties(Duration orphanRetention) {
        return new MediaProperties(Path.of("private"), DataSize.ofMegabytes(1), Duration.ofDays(30), orphanRetention);
    }
}
