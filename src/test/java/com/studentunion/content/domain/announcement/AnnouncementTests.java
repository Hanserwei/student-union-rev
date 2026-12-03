package com.studentunion.content.domain.announcement;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("公告新近标记")
class AnnouncementTests {

    @ParameterizedTest
    @CsvSource({"-1,false", "0,true", "259199,true", "259200,false"})
    @DisplayName("从发布时刻开始标新，满 72 小时移除标记")
    void computesRecency(long secondsSincePublication, boolean expected) {
        Instant start = Instant.parse("2026-01-03T00:00:00Z");

        assertThat(Announcement.isNew(start, start.plusSeconds(secondsSincePublication))).isEqualTo(expected);
    }
}
