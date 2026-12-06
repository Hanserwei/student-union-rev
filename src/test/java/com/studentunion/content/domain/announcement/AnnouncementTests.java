package com.studentunion.content.domain.announcement;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.studentunion.content.domain.EditorialArticle;
import com.studentunion.content.domain.Publication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("公告展示规则")
class AnnouncementTests {

    @ParameterizedTest
    @CsvSource({"-1,false", "0,true", "259199,true", "259200,false"})
    @DisplayName("从发布时刻开始标新，满 72 小时移除标记")
    void computesRecency(long secondsSincePublication, boolean expected) {
        Instant start = Instant.parse("2026-01-03T00:00:00Z");

        assertThat(Announcement.isNew(start, start.plusSeconds(secondsSincePublication))).isEqualTo(expected);
    }

    @Test
    @DisplayName("公告取消置顶时也须提交合法位置")
    void rejectsNegativePosition() {
        var current = new Announcement(UUID.randomUUID(), null, AnnouncementCategory.OFFICIAL,
                new EditorialArticle("站务", "摘要", "正文", null), null, "编辑", null, new String[0], new String[0],
                List.of(), true, 0, Publication.startingAt(Instant.EPOCH));

        assertThatIllegalArgumentException().isThrownBy(() -> current.repin(false, -1));
    }

    @Test
    @DisplayName("置顶序号调整保留发布计划")
    void reorderKeepsPublication() {
        Publication published = Publication.startingAt(Instant.EPOCH);
        var announcement = new Announcement(UUID.randomUUID(), null, AnnouncementCategory.OFFICIAL,
                new EditorialArticle("公告", "摘要", "正文", null), null, "编辑", null, new String[0], new String[0],
                List.of(), true, 5, published);

        announcement.reorderPinned(2);

        assertThat(announcement.pinOrder()).isEqualTo(2);
        assertThat(announcement).extracting("publication", "pinned").containsExactly(published, true);
    }
}
