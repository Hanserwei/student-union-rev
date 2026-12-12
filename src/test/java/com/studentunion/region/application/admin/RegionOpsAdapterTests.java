package com.studentunion.region.application.admin;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationAdvisorProxyFactory;
import org.springframework.security.core.context.SecurityContextHolder;

import com.studentunion.region.CitySummary;
import com.studentunion.region.api.RegionOpsPort;
import com.studentunion.region.api.RegionStatsSnapshot;
import com.studentunion.region.application.ReviewCitiesQuery;
import com.studentunion.region.application.admin.view.AdminRegionStats;
import com.studentunion.region.infrastructure.AdminRegionReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("地区运营端口")
class RegionOpsAdapterTests {
    private final AdminRegionReader reader = mock();
    private final ReviewCitiesQuery reviewCities = mock();
    private final RegionOpsPort port = AuthorizationAdvisorProxyFactory.withDefaults()
            .proxy(new RegionOpsAdapter(reader, reviewCities));

    @AfterEach
    void clearActor() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("管理员读取城市和行政区各自的总数及启用数")
    void mapsStats() {
        authenticate(ActorRole.ADMIN);
        when(reader.stats()).thenReturn(new AdminRegionStats(4, 3, 21, 17));

        assertThat(port.stats()).isEqualTo(new RegionStatsSnapshot(4, 3, 21, 17));
    }

    @Test
    @DisplayName("审核员不能通过运营端口读取全站统计")
    void rejectsReviewerStats() {
        authenticate(ActorRole.REVIEWER);

        assertThatThrownBy(port::stats).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(reader);
    }

    @Test
    @DisplayName("按实际审核员查询授权城市并保留站点顺序")
    void delegatesReviewCities() {
        CurrentUser actor = authenticate(ActorRole.REVIEWER);
        List<CitySummary> cities = List.of(
                new CitySummary("cq", "重庆", "cq.example.org", null),
                new CitySummary("cd", "成都", "cd.example.org", null));
        when(reviewCities.forReviewer(actor)).thenReturn(cities);

        assertThat(port.reviewCities(actor)).containsExactlyElementsOf(cities);
    }

    private static CurrentUser authenticate(ActorRole role) {
        String id = UUID.randomUUID().toString();
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(id, null, role.authority()));
        return new CurrentUser(id, Set.of(role));
    }
}
