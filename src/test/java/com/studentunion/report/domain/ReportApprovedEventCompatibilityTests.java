package com.studentunion.report.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import com.studentunion.report.ReportApprovedEvent;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("历史报告事件回放")
class ReportApprovedEventCompatibilityTests {
    @Test
    @DisplayName("旧 JSON 仅记录凭证核验时不会推导媒体授权奖励")
    void legacyEventWithoutMediaFact() {
        JsonMapper mapper = JsonMapper.builder().findAndAddModules().build();

        ReportApprovedEvent event = mapper.readValue("""
                {"eventId":"94f9ec7c-f78d-4acc-9b6d-f9c664db3511","occurredAt":"2025-01-01T01:00:00Z",
                 "reportId":"62fd909f-6fd9-4531-810b-164e476a1be2","cityCode":{"value":"cd"},
                 "listingId":"62fd909f-6fd9-4531-810b-164e476a1be3","authorUserId":null,
                 "hasVerifiedEvidence":true,"publishedAt":"2025-01-01T01:00:00Z"}
                """, ReportApprovedEvent.class);

        assertThat(event.authorizedMediaBonus()).isFalse();
    }
}
