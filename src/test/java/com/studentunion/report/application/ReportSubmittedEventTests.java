package com.studentunion.report.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.PublishedListingRef;
import com.studentunion.media.ReviewEvidenceClaim;
import com.studentunion.media.ReviewEvidencePort;
import com.studentunion.report.ReportSubmittedEvent;
import com.studentunion.report.application.view.SubmissionReceipt;
import com.studentunion.report.domain.Report;
import com.studentunion.report.domain.ReportRepository;
import com.studentunion.report.domain.form.ReportContent;
import com.studentunion.report.infrastructure.ReportEvidenceLinks;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("报告提交后的待审通知")
class ReportSubmittedEventTests {
    private static final CityCode CITY = new CityCode("cd");
    private static final UUID AUTHOR = UUID.randomUUID();
    private static final CurrentUser MEMBER = new CurrentUser(AUTHOR.toString(), Set.of(ActorRole.MEMBER));
    private static final PublishedListingRef LISTING = new PublishedListingRef(UUID.randomUUID(), CITY, "A1",
            "示例", AvailabilityStatus.OPEN);
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final ReportContent CONTENT = new ReportContent("本次体验的安排和介绍一致。", 4, 5, null,
            "25-34", null, null, List.of(), null);
    private static final ReviewEvidenceClaim CLAIM = new ReviewEvidenceClaim(UUID.randomUUID(), "仅用于认领");

    private final PublicListingLookup listings = mock();
    private final ReviewEvidencePort evidences = mock();
    private final ReportRepository reports = mock();
    private final ReportEvidenceLinks links = mock();
    private final ReportSubmissions submissions = new ReportSubmissions(listings, evidences, reports, links,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("会员投稿保存时登记一次待审事件，匿名选择不影响会员标记")
    void publishesAfterLinking(boolean anonymous) {
        when(listings.requirePublished(CITY, "A1")).thenReturn(LISTING);
        List<ReviewEvidenceClaim> claims = List.of(CLAIM);

        SubmissionReceipt receipt = submissions.submit(CITY, "A1", MEMBER, anonymous, CONTENT, claims);

        InOrder order = inOrder(reports, evidences, links);
        ArgumentCaptor<Report> report = ArgumentCaptor.forClass(Report.class);
        order.verify(reports).save(report.capture());
        order.verify(evidences).bindToReport(receipt.reportId(), claims, AUTHOR, CITY);
        order.verify(links).append(receipt.reportId(), List.of(CLAIM.assetId()), NOW);
        order.verifyNoMoreInteractions();

        ReportSubmittedEvent event = submission(report.getValue());
        assertThat(event.eventId()).isNotNull().isNotEqualTo(receipt.reportId());
        assertThat(event.reportId()).isEqualTo(receipt.reportId());
        assertThat(event.listingId()).isEqualTo(LISTING.listingId());
        assertThat(event.cityCode()).isEqualTo(CITY);
        assertThat(event.displayCode()).isEqualTo(LISTING.displayCode());
        assertThat(event.evidenceCount()).isOne();
        assertThat(report.getValue().anonymous()).isEqualTo(anonymous);
        assertThat(report.getValue().guestSubmission()).isFalse();
        assertThat(event.occurredAt()).isEqualTo(receipt.submittedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("无凭证的游客投稿也发布事件，匿名强制为真")
    void guestSubmissionIsAnonymous() {
        when(listings.requirePublished(CITY, "A1")).thenReturn(LISTING);

        submissions.submit(CITY, "A1", CurrentUser.guest(), false, CONTENT, List.of());

        ArgumentCaptor<Report> report = ArgumentCaptor.forClass(Report.class);
        verify(reports).save(report.capture());
        ReportSubmittedEvent captured = submission(report.getValue());
        assertThat(report.getValue().guestSubmission()).isTrue();
        assertThat(report.getValue().anonymous()).isTrue();
        assertThat(captured.evidenceCount()).isZero();
        verifyNoInteractions(evidences, links);
    }

    @Test
    @DisplayName("凭证认领异常上抛并停止后续关联写入")
    void propagatesClaimFailure() {
        when(listings.requirePublished(CITY, "A1")).thenReturn(LISTING);
        List<ReviewEvidenceClaim> claims = List.of(CLAIM);
        doThrow(new ConflictException("凭证已认领")).when(evidences)
                .bindToReport(any(UUID.class), eq(claims), eq(AUTHOR), eq(CITY));

        assertThatThrownBy(() -> submissions.submit(CITY, "A1", MEMBER, true, CONTENT, claims))
                .isInstanceOf(ConflictException.class);

        verifyNoInteractions(links);
    }

    private static ReportSubmittedEvent submission(Report report) {
        Object pending = ReflectionTestUtils.invokeMethod(report, "domainEvents");
        assertThat(pending).isInstanceOf(List.class);
        List<?> events = (List<?>) pending;
        assertThat(events).hasSize(1);
        return (ReportSubmittedEvent) events.getFirst();
    }
}
