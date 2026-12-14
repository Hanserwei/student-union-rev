package com.studentunion.telegrambot.handler.content;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.report.api.ReportPinSnapshot;
import com.studentunion.report.api.ReportReviewSnapshot;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.handler.review.query.ReviewReport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("已通过且合规报告的管理员置顶")
class ContentCommandReportPinTests extends ContentCommandFixture {

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("按钮保留原版本，保存后按回执签发反向按钮")
    void togglesPin(boolean pinned) {
        when(queries.report(operator.actor(), ID)).thenReturn(compliant(pinned));
        when(reports.pinReport(ID, !pinned, 11L, "cd", operator.actor()))
                .thenReturn(new ReportPinSnapshot(!pinned, 12L));

        TelegramText prompt = command("/report_pin " + ID);
        assertThat(prompt.text()).doesNotContain("正文", "花名");
        click(pinned ? "取消置顶" : "置顶");

        verify(reports).pinReport(ID, !pinned, 11L, "cd", operator.actor());
        assertThat(action(pinned ? "置顶" : "取消置顶").expectedVersion()).isEqualTo(12);
    }

    @ParameterizedTest
    @CsvSource({"PENDING_REVIEW, PENDING", "REJECTED, PENDING", "APPROVED, REVOKED", "APPROVED, PENDING"})
    @DisplayName("审核或合规任一状态不满足时不签发置顶按钮")
    void requiresApprovalAndCompliance(String review, String compliance) {
        var detail = new ReportReviewSnapshot(ID, UUID.randomUUID(), "A12", "花名", "正文", 0,
                false, false, review, compliance, false, Instant.EPOCH, 11);
        when(queries.report(operator.actor(), ID)).thenReturn(new ReviewReport(CD, detail));

        TelegramText prompt = command("/report_pin " + ID);

        assertThat(buttons()).extracting(button -> button.text()).containsExactly("← 返回首页");
        verifyNoInteractions(reports);
    }

    @Test
    @DisplayName("按钮签发后城市停用，写入前重新检查授权")
    void refusesDisabledCity() {
        when(queries.report(operator.actor(), ID)).thenReturn(compliant(false));
        command("/report_pin " + ID);
        doThrow(new ForbiddenException("城市已停用")).when(authorization).requireReview(operator.actor(), CD);

        assertThatThrownBy(() -> click("置顶")).isInstanceOf(ForbiddenException.class);

        verifyNoInteractions(reports);
    }

    @Test
    @DisplayName("置顶冲突时按原城刷新，合规已撤销则移除操作入口")
    void removesControlsWhenRevoked() {
        when(queries.report(operator.actor(), ID)).thenReturn(compliant(false));
        when(reports.pinReport(ID, true, 11, "cd", operator.actor())).thenThrow(new ConflictException("报告已变更"));
        var revoked = new ReportReviewSnapshot(ID, UUID.randomUUID(), "A12", "花名", "正文", 0,
                true, false, "APPROVED", "REVOKED", false, Instant.EPOCH, 12);
        when(queries.report(operator.actor(), CD, ID)).thenReturn(new ReviewReport(CD, revoked));

        command("/report_pin " + ID);
        TelegramText updated = click("置顶");

        assertThat(updated.text()).contains("409", "刷新");
        assertThat(action("↻ 刷新").payload().has("pinned")).isFalse();
        assertThat(click("↻ 刷新").text()).contains("合规有效");
        assertThat(buttons()).extracting(button -> button.text()).containsExactly("← 返回首页");
        verify(reports).pinReport(ID, true, 11, "cd", operator.actor());
    }

    private static ReviewReport compliant(boolean pinned) {
        return new ReviewReport(CD, new ReportReviewSnapshot(ID, UUID.randomUUID(), "A12", "花名", "正文", 0,
                true, false, "APPROVED", "VERIFIED", pinned, Instant.EPOCH, 11));
    }
}
