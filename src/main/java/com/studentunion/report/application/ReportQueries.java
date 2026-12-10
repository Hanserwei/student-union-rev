package com.studentunion.report.application;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.PublishedListingCardSummary;
import com.studentunion.catalog.PublishedListingRef;
import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.report.application.view.PersonalReport;
import com.studentunion.report.application.view.PublicReportDetail;
import com.studentunion.report.application.view.PublicReportSummary;
import com.studentunion.report.application.view.ReportAuthor;
import com.studentunion.report.application.view.ReportListing;
import com.studentunion.report.infrastructure.PersonalReportReader;
import com.studentunion.report.infrastructure.PersonalReportRow;
import com.studentunion.report.infrastructure.PublicDetailRow;
import com.studentunion.report.infrastructure.PublicReportReader;
import com.studentunion.report.infrastructure.PublicSummaryRow;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 以可重复读快照协调报告、公开档案和作者白名单，确保计数与展示资料同版。 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ReportQueries {
    private final PublicReportReader reports;
    private final PersonalReportReader personal;
    private final PublicListingLookup listings;
    private final UserProfileLookup profiles;

    ReportQueries(PublicReportReader reports, PersonalReportReader personal, PublicListingLookup listings,
            UserProfileLookup profiles) {
        this.reports = reports;
        this.personal = personal;
        this.listings = listings;
        this.profiles = profiles;
    }

    /** 校验当前城市档案可见性，一次补全本页允许公开的作者。 */
    public PageResult<PublicReportSummary> list(CityCode city, String code, PageQuery page) {
        PublishedListingRef listing = listings.requirePublished(city, code);
        PageResult<PublicSummaryRow> rows = reports.list(city, listing.listingId(), page);
        // SQL 投影已清除匿名身份，批量补全也无法观察匿名作者标识。
        List<UUID> ids = rows.items().stream().map(PublicSummaryRow::visibleAuthor).filter(Objects::nonNull).distinct()
                .toList();
        Map<UUID, PublicAuthorSummary> authors = ids.isEmpty() ? Map.of() : profiles.findPublicAuthors(ids);
        List<PublicReportSummary> summaries = rows.items().stream().map(row -> row.project(
                row.visibleAuthor() == null ? null : publicAuthor(authors.get(row.visibleAuthor())))).toList();
        return new PageResult<>(summaries, page, rows.totalElements());
    }

    /** 不可见报告、异城报告与下架档案统一隐藏。
     * @throws ResourceNotFoundException 报告或关联档案在当前城市不可见
     */
    public PublicReportDetail detail(CityCode city, UUID reportId) {
        PublicDetailRow row = reports.detail(city, reportId).orElseThrow(ReportQueries::missing);
        PublishedListingCardSummary listing = listings.findPublishedCardsByIds(List.of(row.listingId()))
                .get(row.listingId());
        if (listing == null || !listing.cityCode().equals(city.value())) {
            throw missing();
        }
        UUID authorId = row.report().visibleAuthor();
        ReportAuthor author = authorId == null ? null : publicAuthor(profiles.findPublicAuthor(authorId).orElse(null));
        return row.detail(new ReportListing(city.value(), listing.displayCode(), listing.stageName(),
                listing.coverThumbnailUrl()), author);
    }

    /** 当前账号跨城市查看本人提交，档案下架后仍保留历史报告。 */
    public PageResult<PersonalReport> mine(CurrentUser actor, PageQuery page) {
        if (actor.principalId() == null) {
            throw new ForbiddenException("个人报告需要有效账号");
        }
        PageResult<PersonalReportRow> rows = personal.list(UUID.fromString(actor.principalId()), page);
        List<UUID> listingIds = rows.items().stream().map(PersonalReportRow::listingId).distinct().toList();
        Map<UUID, PublishedListingCardSummary> cards = listings.findPublishedCardsByIds(listingIds);
        return new PageResult<>(rows.items().stream().map(row -> row.withCard(cards.get(row.listingId()))).toList(),
                page, rows.totalElements());
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("报告不存在或当前不可见");
    }

    private static @Nullable ReportAuthor publicAuthor(@Nullable PublicAuthorSummary profile) {
        return profile == null
                ? null
                : new ReportAuthor(profile.displayName(),
                        profile.avatarUrl() == null ? null : profile.avatarUrl().value());
    }
}
