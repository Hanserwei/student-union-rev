package com.studentunion.content.domain.faq;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.content.domain.PublishStatus;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("问答展示顺序")
class FaqOrderTests {
    @Test
    @DisplayName("已发布的问答重排后保留原发布状态与官方解答时间")
    void reorderPreservesPublication() {
        Instant updated = Instant.parse("2026-01-01T00:00:00Z");
        FaqItem faq = new FaqItem(UUID.randomUUID(), null, "问题", "答案", 8,
                PublishStatus.PUBLISHED, updated, "", new String[0]);

        faq.reorder(1);

        assertThat(faq).extracting("sortOrder", "publishStatus", "updatedAt")
                .containsExactly(1, PublishStatus.PUBLISHED, updated);
    }
}
