package com.studentunion.telegrambot.handler.review;

import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.report.api.ReportReviewSnapshot;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramText;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("审核私聊只发送文字和受控后台链接")
class ReviewCommandComplianceTests extends ReviewCommandFixture {

    @AfterEach
    void onlyTextAndNoApprovalActions() {
        assertThat(handler().callbackActions()).noneMatch(name -> name.contains("approve") || name.contains("verify"));
        assertThat(mockingDetails(api).getInvocations()).isNotEmpty()
                .allSatisfy(call -> assertThat(call.getMethod().getName()).isIn("sendMessage", "editMessageText"));
    }

    @Test
    @DisplayName("报告展示脱敏字段和实际提交时间，通过入口只能跳转 Web")
    void reportOffersOnlyWebApproval() {
        pendingReport();

        TelegramText response = command("/report " + REPORT);

        verify(reports, never()).pendingQueue(any(), any(), any());
        assertThat(response.text()).contains("cd", "A12", "小雪", "环境舒适", "可审阅凭证 2", "版本 9", SUBMITTED.toString())
                .doesNotContain(operator.username(), operator.userId().toString(), LISTING.toString(), "https://");
        assertThat(buttons()).extracting(InlineKeyboardButton::text)
                .containsExactly("🌐 去后台看图审核", "驳回报告", "← 返回审核中心", "← 返回首页");
        assertThat(buttons().getFirst()).isEqualTo(new InlineKeyboardButton("🌐 去后台看图审核", null,
                "https://console.example.org/app/review/reports/" + REPORT));
        assertThat(action("驳回报告").payload().toString()).doesNotContain("环境舒适", "小雪");
    }

    @Test
    @DisplayName("疑似联系方式和材料链接不回显，已撤销报告不能再次撤销")
    void hidesSensitiveText() {
        when(reports.reviewDetail(operator.actor(), CD, REPORT)).thenReturn(new ReportReviewSnapshot(
                REPORT, LISTING, "A12", "@hidden", "材料 https://private.example.org/image", 1,
                true, true, "APPROVED", "REVOKED", false, SUBMITTED, 15));

        TelegramText response = command("/report " + REPORT);

        assertThat(response.text()).contains("已隐去", "合规已失效").doesNotContain("private", "@hidden", "image");
        assertThat(buttons()).extracting(InlineKeyboardButton::text).containsExactly("🌐 打开审核台", "← 返回审核中心", "← 返回首页");
    }

    @Test
    @DisplayName("普通审核员按同城标识读取待审摘要，核验入口只有 Web 链接")
    void reviewerSeesNoMediaOrVerificationButton() {
        PageQuery query = PageQuery.of(0, PageQuery.MAX_SIZE);
        when(catalog.pendingListing(operator.actor(), CD, LISTING))
                .thenReturn(Optional.of(pendingListings(query).items().getFirst()));

        TelegramText response = command("/listing_review " + LISTING);

        assertThat(response.text()).contains("cd", "待核验", "A12", "小雪", "版本 7").doesNotContain("https://");
        assertThat(buttons()).contains(new InlineKeyboardButton("🌐 去后台看图审核", null,
                "https://console.example.org/app/review/listings/" + LISTING));
        verify(catalog, never()).listingDetail(any(), any());
        verify(catalog, never()).reviewQueue(any(), any(), any());
    }
}
