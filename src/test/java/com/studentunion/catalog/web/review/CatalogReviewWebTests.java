package com.studentunion.catalog.web.review;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.catalog.application.admin.listing.ListingWorkspace;
import com.studentunion.catalog.application.admin.listing.view.AdminListingFilter;
import com.studentunion.catalog.application.admin.listing.view.ListingReviewStats;
import com.studentunion.catalog.application.review.ListingReviewPreviews;
import com.studentunion.catalog.application.review.ListingReviews;
import com.studentunion.catalog.domain.listing.ComplianceStatus;
import com.studentunion.catalog.domain.listing.Listing;
import com.studentunion.catalog.domain.profile.ListingMedia;
import com.studentunion.catalog.domain.profile.MediaType;
import com.studentunion.catalog.infrastructure.admin.listing.AdminListingReader;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaFile;
import com.studentunion.catalog.infrastructure.gallery.MemberMediaStorage;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.AccessLevel;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.security.ReviewCityAuthorizer;
import com.studentunion.shared.security.ReviewCityDirectory;
import com.studentunion.shared.security.ReviewerCityGrantLookup;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ListingReviewController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class,
        ReviewCityAuthorizer.class, ListingReviews.class, ListingReviewPreviews.class})
@DisplayName("档案审核城市授权与实拍预览")
class CatalogReviewWebTests {
    private static final UUID ACTOR = UUID.randomUUID();
    private static final UUID ID = UUID.randomUUID();
    private static final CityCode CD = new CityCode("cd");
    private static final CityCode CQ = new CityCode("cq");
    private static final String LISTINGS = "/api/v1/review/listings";
    private static final String PREVIEW = "/api/v1/review/cities/{city}/listings/{id}/real-shots/{media}/original";
    @Autowired
    MockMvc mvc;
    @MockitoBean
    AdminAuditRecorder audit;
    @MockitoBean
    ListingWorkspace workspace;
    @MockitoBean
    AdminListingReader reader;
    @MockitoBean
    MemberMediaStorage files;
    @MockitoBean
    ReviewerCityGrantLookup grants;
    @MockitoBean
    ReviewCityDirectory directory;

    @BeforeEach
    void grants() {
        when(directory.enabledCities()).thenReturn(Set.of(CD, CQ));
        when(grants.grantedCities(ACTOR)).thenReturn(Set.of("cd"));
    }

    @Test
    @DisplayName("授权城市的工作队列默认待审核")
    void defaultPendingQueue() throws Exception {
        PageQuery page = PageQuery.of(0);
        when(reader.search(new AdminListingFilter(CD, null, null, ComplianceStatus.PENDING, null, null), page))
                .thenReturn(new PageResult<>(List.of(), page, 0));

        mvc.perform(get(LISTINGS).with(user(ACTOR.toString()).roles(ActorRole.REVIEWER.roleName()))
                .header(CityContextResolver.CITY_HEADER, "cd"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("异城审核员无法查询队列")
    void crossCityForbidden() throws Exception {
        mvc.perform(get(LISTINGS).with(user(ACTOR.toString()).roles(ActorRole.REVIEWER.roleName()))
                .header(CityContextResolver.CITY_HEADER, "cq"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(reader);
    }

    @Test
    @DisplayName("管理员可查看其他已启用站点的统计")
    void adminMayReadStats() throws Exception {
        when(reader.stats(CQ)).thenReturn(new ListingReviewStats(2, 3, 4));
        mvc.perform(get(LISTINGS + "/stats").with(user(ACTOR.toString()).roles(ActorRole.ADMIN.roleName()))
                .header(CityContextResolver.CITY_HEADER, "cq"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pendingCount").value(2));
    }

    @Test
    @DisplayName("管理员也不能在错误城市预览目标档案")
    void wrongCityIsNotFound() throws Exception {
        when(workspace.require(ID, CQ)).thenThrow(new ResourceNotFoundException("本城没有该档案"));
        mvc.perform(get(LISTINGS + "/{id}", ID).with(user(ACTOR.toString()).roles(ActorRole.ADMIN.roleName()))
                .header(CityContextResolver.CITY_HEADER, "cq"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("审核员可预览授权城市的未发布会员素材，浏览器禁止缓存")
    void previewNoStore() throws Exception {
        UUID media = UUID.randomUUID();
        Listing listing = mock(Listing.class);
        when(workspace.require(ID, CD)).thenReturn(listing);
        when(listing.media()).thenReturn(Set.of(new ListingMedia(media, AccessLevel.MEMBER_ONLY, MediaType.IMAGE,
                null, null, 0, false)));
        byte[] bytes = {1, 2};
        when(files.read(media, false, "IMAGE")).thenReturn(new MemberMediaFile(new ByteArrayResource(bytes),
                org.springframework.http.MediaType.IMAGE_JPEG));

        mvc.perform(get(LISTINGS + "/{id}/real-shots/{media}/original", ID, media)
                .with(user(ACTOR.toString()).roles(ActorRole.REVIEWER.roleName()))
                .header(CityContextResolver.CITY_HEADER, "cd"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().bytes(bytes));
    }

    @Test
    @DisplayName("原生视频请求按路径城市与字节范围读取实拍，沿用私有缓存策略")
    void rangePreviewByCity() throws Exception {
        UUID media = UUID.randomUUID();
        Listing listing = mock(Listing.class);
        when(workspace.require(ID, CD)).thenReturn(listing);
        when(listing.media()).thenReturn(Set.of(new ListingMedia(media, AccessLevel.MEMBER_ONLY, MediaType.VIDEO,
                null, null, 0, false)));
        when(files.read(media, false, "VIDEO")).thenReturn(new MemberMediaFile(
                new ByteArrayResource(new byte[]{1, 2, 3, 4, 5}),
                new org.springframework.http.MediaType("video", "mp4")));

        mvc.perform(get(PREVIEW, "cd", ID, media).header("Range", "bytes=1-3")
                .header(CityContextResolver.CITY_HEADER, "BAD!")
                .with(user(ACTOR.toString()).roles(ActorRole.REVIEWER.roleName())))
                .andExpect(status().isPartialContent())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Content-Range", "bytes 1-3/5"))
                .andExpect(content().contentType("video/mp4"))
                .andExpect(content().bytes(new byte[]{2, 3, 4}));
    }

    @Test
    @DisplayName("审核员更改 URL 城市时在读取档案或文件前被拒绝")
    void deniesUnauthorizedPreviewCity() throws Exception {
        mvc.perform(get(PREVIEW, "cq", ID, UUID.randomUUID()).header(CityContextResolver.CITY_HEADER, "cd")
                .with(user(ACTOR.toString()).roles(ActorRole.REVIEWER.roleName())))
                .andExpect(status().isForbidden());
        verifyNoInteractions(workspace, files);
    }

    @Test
    @DisplayName("管理员使用错误城市预览实拍仍返回 404")
    void previewHidesListingInAnotherCity() throws Exception {
        when(workspace.require(ID, CQ)).thenThrow(new ResourceNotFoundException("档案不存在"));

        mvc.perform(get(PREVIEW, "cq", ID, UUID.randomUUID())
                .with(user(ACTOR.toString()).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isNotFound());
        verifyNoInteractions(files);
    }

    @Test
    @DisplayName("非法实拍城市路径返回 INVALID_CITY_CODE")
    void rejectsInvalidPreviewCity() throws Exception {
        mvc.perform(get(PREVIEW, "BAD!", ID, UUID.randomUUID())
                .with(user(ACTOR.toString()).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CITY_CODE"));
        verifyNoInteractions(workspace, files);
    }

    @ParameterizedTest
    @ValueSource(strings = {"verify", "revoke"})
    @DisplayName("跨城审核写入先检查城市授权，拒绝后不接触目标对象")
    void prohibitsCrossCityDecisions(String decision) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        mvc.perform(post(LISTINGS + "/{id}/" + decision, ID)
                .with(user(ACTOR.toString()).roles(ActorRole.REVIEWER.roleName()))
                .header(CityContextResolver.CITY_HEADER, "cq").cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(payload(decision)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(workspace);
    }

    @ParameterizedTest
    @ValueSource(strings = {"verify", "revoke"})
    @DisplayName("同城审核员持有真实 CSRF 后可提交带版本的决定")
    void allowsLocalDecisions(String decision) throws Exception {
        Listing listing = mock(Listing.class);
        when(workspace.edit(ID, CD, 3)).thenReturn(listing);
        Cookie csrf = CsrfTestTokens.issue(mvc);

        mvc.perform(post(LISTINGS + "/{id}/" + decision, ID)
                .with(user(ACTOR.toString()).roles(ActorRole.REVIEWER.roleName()))
                .header(CityContextResolver.CITY_HEADER, "cd").cookie(csrf)
                .header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(payload(decision)))
                .andExpect(status().isOk());
        verify(workspace).save(eq(listing), any(), any(), any());
    }

    private static String payload(String decision) {
        return "verify".equals(decision) ? """
                {"contentLawful":true,"publicationAuthorized":true,"expectedVersion":3,"note":"已核验"}
                """ : """
                {"reason":"授权撤回","expectedVersion":3}
                """;
    }
}
