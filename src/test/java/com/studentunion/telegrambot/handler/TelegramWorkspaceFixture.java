package com.studentunion.telegrambot.handler;

import java.math.BigInteger;
import java.util.List;

import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.auction.api.AuctionStatsSnapshot;
import com.studentunion.catalog.PublicListingLookup;
import com.studentunion.catalog.api.CatalogAdminStatsSnapshot;
import com.studentunion.catalog.api.CatalogOpsPort;
import com.studentunion.content.api.ContentOpsPort;
import com.studentunion.identity.api.IdentityOpsPort;
import com.studentunion.identity.api.IdentityStatsSnapshot;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.api.IncentiveStatsSnapshot;
import com.studentunion.media.api.MediaOpsPort;
import com.studentunion.media.api.MediaStatsSnapshot;
import com.studentunion.region.api.RegionOpsPort;
import com.studentunion.report.api.ReportAdminStatsSnapshot;
import com.studentunion.report.api.ReportOpsPort;
import com.studentunion.shared.audit.AdminAuditQueryService;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.shared.system.PublicationOverview;
import com.studentunion.shared.system.PublicationStats;
import com.studentunion.telegrambot.speech.BotSpeechCounterRepository;
import com.studentunion.telegrambot.testsupport.AdminCommandChat;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 保留真实的处理器、分发器和 PNG 绘制，统计及写入端口在每个测试内单独提供。 */
abstract class TelegramWorkspaceFixture {
    final IdentityOpsPort identity = mock();
    final IncentiveOpsPort incentives = mock();
    final BotSpeechCounterRepository counters = mock();
    final ReviewCityAuthorizer cities = mock();
    final ModulithEventOpsService events = mock();
    final MediaOpsPort media = mock();
    final CatalogOpsPort catalog = mock();
    final AuctionOpsPort auctions = mock();
    final ReportOpsPort reports = mock();
    final ContentOpsPort content = mock();
    final AdminCommandChat chat = new AdminCommandChat(null, identity, incentives, counters, cities, events,
            mock(RegionOpsPort.class), catalog, mock(PublicListingLookup.class),
            content, media, reports,
            auctions, mock(AdminAuditQueryService.class));

    void dashboard() {
        when(catalog.adminStats(null)).thenReturn(mock(CatalogAdminStatsSnapshot.class));
        when(reports.adminStats(null)).thenReturn(new ReportAdminStatsSnapshot(12, 1, 0, 0, 0, 0));
        when(media.stats(null)).thenReturn(mock(MediaStatsSnapshot.class));
        PublicationStats stats = mock();
        when(events.stats()).thenReturn(stats);
        when(events.overview()).thenReturn(new PublicationOverview(stats, List.of()));
        when(auctions.stats()).thenReturn(mock(AuctionStatsSnapshot.class));
        when(incentives.stats())
                .thenReturn(new IncentiveStatsSnapshot(12, BigInteger.TEN, BigInteger.ONE, 0, 0, 0, null));
        when(identity.stats()).thenReturn(mock(IdentityStatsSnapshot.class));
    }

}
