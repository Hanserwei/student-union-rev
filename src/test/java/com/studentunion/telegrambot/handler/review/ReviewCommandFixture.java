package com.studentunion.telegrambot.handler.review;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;

import com.studentunion.catalog.AvailabilityStatus;
import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.api.CatalogListingBrief;
import com.studentunion.catalog.api.CatalogListingSnapshot;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.report.api.ReportQueueBrief;
import com.studentunion.report.api.ReportReviewSnapshot;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.telegrambot.handler.review.query.ReviewQueryService;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.textCards;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 授权目录和业务快照可在每轮点击之间变化，处理器和真实链接构建器贯穿同一对话。 */
abstract class ReviewCommandFixture extends CommandTestChat {
    static final CityCode CD = new CityCode("cd");
    static final CityCode CQ = new CityCode("cq");
    static final UUID REPORT = UUID.randomUUID();
    static final UUID LISTING = UUID.randomUUID();
    static final Instant SUBMITTED = Instant.parse("2026-11-20T05:23:10Z");

    final ReportOpsPort reports = mock();
    final CatalogOpsPort catalog = mock();
    final ReviewCityAuthorizer authorization = mock();
    final PublicListingLookup published = mock();
    private final ReviewCards cards = new ReviewCards(callbacks, links);
    private final ReviewQueryService queries = new ReviewQueryService(authorization, reports, catalog, published);
    private final ReviewCommandHandler handler = new ReviewCommandHandler(textCards(api, callbacks),
            new ReviewWorkspace(queries, reports, catalog, callbacks, textCards(api, callbacks)), queries, cards,
            new ReviewDecisionService(queries, cards, conversations, reports, catalog));

    @BeforeEach
    void grantCity() {
        when(authorization.grantedCities(any())).thenReturn(Set.of(CD));
    }

    @Override
    protected ReviewCommandHandler handler() {
        return handler;
    }

    void pendingReport() {
        when(reports.reviewDetail(operator.actor(), CD, REPORT)).thenReturn(
                new ReportReviewSnapshot(REPORT, LISTING, "A12", "小雪", "环境舒适", 2,
                        true, false, "PENDING_REVIEW", "PENDING", false, SUBMITTED, 9));
        when(reports.pendingQueue(eq(operator.actor()), eq(CD), any()))
                .thenAnswer(call -> new PageResult<>(List.of(queueItem()), call.getArgument(2), 1));
    }

    void verifiedListing() {
        when(catalog.listingDetail(LISTING, CD)).thenReturn(
                new CatalogListingSnapshot(LISTING, CD.value(), "A12", "小雪", AvailabilityStatus.OPEN,
                        "PUBLISHED", "VERIFIED", 3, SUBMITTED, 17));
    }

    static ReportQueueBrief queueItem() {
        return new ReportQueueBrief(REPORT, LISTING, "A12", "小雪", "旧正文", 3,
                true, false, SUBMITTED, 8);
    }

    static PageResult<CatalogListingBrief> pendingListings(PageQuery page) {
        var listing = new CatalogListingBrief(LISTING, CD.value(), "A12", "小雪",
                AvailabilityStatus.UNKNOWN, "DRAFT", "PENDING", 7);
        return new PageResult<>(List.of(listing), page, 1);
    }
}
