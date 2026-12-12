package com.studentunion.telegrambot.notification;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.studentunion.catalog.ListingIdentitySummary;
import com.studentunion.catalog.ListingPendingReviewEvent;
import com.studentunion.report.ReportSubmittedEvent;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.telegrambot.client.TelegramText;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Telegram 领域事件的分城审核提醒")
class DomainEventNotifierTests extends NotifierFixture {
    private static final long REVIEWER = 81;
    private static final CityCode CITY = new CityCode("cd");
    private static final UUID LISTING = UUID.randomUUID();
    private static final ReportSubmittedEvent REPORT = new ReportSubmittedEvent(UUID.randomUUID(), UUID.randomUUID(),
            LISTING, CITY, "CD-21", 3, true, true, NOW);
    private static final ListingPendingReviewEvent PENDING = new ListingPendingReviewEvent(
            UUID.randomUUID(), LISTING, CITY, "CD-21", "青禾", NOW);

    @Test
    @DisplayName("关闭 Bot 后不查询审核收件人和档案")
    void ignoresReviewsWhenDisabled() {
        DomainEventNotifier disabled = notifier(DISABLED, CHANNEL);

        disabled.onReportSubmitted(REPORT);
        disabled.onListingPendingReview(PENDING);

        verifyNoInteractions(operators, listings, api);
    }

    @Test
    @DisplayName("报告仅发同城审核收件人，以投稿编号和同城档案花名定位，只附凭证数量和管理台链接")
    void limitsReportToCityScope() {
        when(operators.activeReviewerTelegramUserIds(CITY)).thenReturn(List.of(REVIEWER, ADMIN));
        when(listings.findIdentities(List.of(LISTING)))
                .thenReturn(Map.of(LISTING, new ListingIdentitySummary(LISTING, CITY, "已改号", "青禾")));

        notifier.onReportSubmitted(REPORT);

        TelegramText card = deliveredTo(REVIEWER);
        assertThat(card.text()).contains("cd", "CD-21", "青禾", "凭证 3")
                .doesNotContain("已改号", "游客", "匿名", LISTING.toString(), "https://");
        assertButton(card, "/review/reports/" + REPORT.reportId());
        assertThat(deliveredTo(ADMIN)).isEqualTo(card);
        verify(operators).activeReviewerTelegramUserIds(CITY);
        verifyNoMoreInteractions(operators, api);
    }

    @Test
    @DisplayName("档案查询结果跨城时不泄露花名")
    void rejectsCrossCityIdentity() {
        when(operators.activeReviewerTelegramUserIds(CITY)).thenReturn(List.of(REVIEWER));
        when(listings.findIdentities(List.of(LISTING))).thenReturn(Map.of(LISTING,
                new ListingIdentitySummary(LISTING, new CityCode("cq"), "CQ-10", "其他城市花名")));

        notifier.onReportSubmitted(REPORT);

        assertThat(deliveredTo(REVIEWER).text()).contains("CD-21", "待核对").doesNotContain("其他城市花名", "CQ-10");
    }

    @Test
    @DisplayName("无本城收件人时不读档案也不回退到公共频道")
    void skipsEmptyScope() {
        notifier.onReportSubmitted(REPORT);

        verify(operators).activeReviewerTelegramUserIds(CITY);
        verifyNoInteractions(listings, api);
    }

    @Test
    @DisplayName("档案待核验只查一次本城授权名单，重投不重复提醒管理员和审核员")
    void deduplicatesListingDelivery() {
        when(operators.activeReviewerTelegramUserIds(CITY)).thenReturn(List.of(REVIEWER, ADMIN));

        notifier.onListingPendingReview(PENDING);
        notifier.onListingPendingReview(PENDING);

        TelegramText card = deliveredTo(REVIEWER);
        assertThat(card.text()).contains("待核验", "cd", "CD-21", "青禾");
        assertButton(card, "/review/listings/" + LISTING);
        assertThat(deliveredTo(ADMIN)).isEqualTo(card);
        verify(operators).activeReviewerTelegramUserIds(CITY);
        verifyNoMoreInteractions(operators, api);
        verifyNoInteractions(listings);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("首位收件人失败不阻断下一位，日志不带目标、花名、异常原文或密钥")
    void isolatesRecipientFailures(CapturedOutput output) {
        long failed = 4_321_987_654L;
        when(operators.activeReviewerTelegramUserIds(CITY)).thenReturn(List.of(failed, REVIEWER));
        doThrow(new IllegalStateException("private-contact")).when(api)
                .sendMessage(eq(failed), any(TelegramText.class));

        notifier.onListingPendingReview(PENDING);

        assertThat(deliveredTo(REVIEWER).text()).contains("待核验");
        assertThat(output.getAll()).contains("通知发送失败")
                .doesNotContain("青禾", Long.toString(failed), "private-contact", CONSOLE);
    }

    @Test
    @DisplayName("档案服务不可用时仍按投稿编号送达待审提醒")
    void sendsReportWithoutStageName() {
        when(operators.activeReviewerTelegramUserIds(CITY)).thenReturn(List.of(REVIEWER));
        when(listings.findIdentities(List.of(LISTING))).thenThrow(new IllegalStateException());

        notifier.onReportSubmitted(REPORT);

        assertThat(deliveredTo(REVIEWER).text()).contains("CD-21", "待核对", "凭证 3");
    }

    @ParameterizedTest
    @ValueSource(strings = {"@private_contact", "https://external.example.org", "token=12345", "13812345678"})
    @DisplayName("送审花名夹带联系方式、链接或凭据时隐去整个字段")
    void redactsUntrustedNames(String sensitive) {
        when(operators.activeReviewerTelegramUserIds(CITY)).thenReturn(List.of(REVIEWER));
        var submitted = new ListingPendingReviewEvent(UUID.randomUUID(), LISTING, CITY, "CD-21", sensitive, NOW);

        notifier.onListingPendingReview(submitted);

        assertThat(deliveredTo(REVIEWER).text()).contains("CD-21", "已隐去").doesNotContain(sensitive);
    }
}
