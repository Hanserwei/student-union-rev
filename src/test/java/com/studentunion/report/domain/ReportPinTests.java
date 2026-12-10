package com.studentunion.report.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.error.ConflictException;

import static com.studentunion.report.domain.ApprovalSamples.confirmed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

@DisplayName("仅当前合规有效的公开报告可运营置顶")
class ReportPinTests {
    private final UUID reviewer = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-12-01T12:00:00Z");
    private final Report report = Report.submit(new CityCode("cd"), UUID.randomUUID(), null, true,
            new ReportContent("本次场地参观安排清晰，预约过程顺利。", 4, 5, null, "25-34", null, null, List.of(), null), 0);

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("已审核且合规的报告支持置顶和取消置顶")
    void publicReport(boolean desired) {
        report.approve(reviewer, confirmed(now, null), now);
        report.pin(!desired);

        report.pin(desired);

        assertThat(report.pinned()).isEqualTo(desired);
    }

    @Test
    @DisplayName("待审报告不能置顶")
    void pending() {
        assertThatExceptionOfType(ConflictException.class).isThrownBy(() -> report.pin(true));
    }

    @Test
    @DisplayName("已驳回报告不能置顶")
    void rejected() {
        report.reject(reviewer, "授权材料不足", now);

        assertThatExceptionOfType(ConflictException.class).isThrownBy(() -> report.pin(true));
    }

    @Test
    @DisplayName("撤销合规时清除置顶，后续任何置顶操作均被拒绝")
    void revoked() {
        report.approve(reviewer, confirmed(now, null), now);
        report.pin(true);
        report.revokeCompliance(reviewer, "已撤回授权", now.plusSeconds(1));

        assertThat(report.pinned()).isFalse();
        assertThatExceptionOfType(ConflictException.class).isThrownBy(() -> report.pin(false));
    }
}
