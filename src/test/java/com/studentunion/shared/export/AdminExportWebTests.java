package com.studentunion.shared.export;

import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan.Filter;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.auction.infrastructure.AdminAuctionReader;
import com.studentunion.catalog.infrastructure.admin.listing.AdminListingReader;
import com.studentunion.identity.infrastructure.admin.AdminIdentityReader;
import com.studentunion.incentive.infrastructure.ranking.AdminRankingReader;
import com.studentunion.media.infrastructure.admin.MediaOpsReader;
import com.studentunion.shared.audit.AdminAuditQueryService;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TestEndpointsController.class, includeFilters = @Filter(type = FilterType.REGEX, pattern = "com\\.studentunion\\..*ExportController"))
@Import({WebSliceTestConfig.class, AdminExportResponses.class})
@DisplayName("七个管理下载入口的授权边界")
class AdminExportWebTests {
    @Autowired
    MockMvc mvc;
    @MockitoBean
    ExportSnapshot snapshot;
    @MockitoBean
    ExportAudit audit;
    @MockitoBean
    AdminAuditQueryService auditLogs;
    @MockitoBean
    MediaOpsReader media;
    @MockitoBean
    AdminIdentityReader identity;
    @MockitoBean
    AdminRankingReader rankings;
    @MockitoBean
    AdminListingReader listings;
    @MockitoBean
    AdminAuctionReader auctions;

    static Stream<Arguments> unauthorizedRequests() {
        return Stream.of("audit-logs", "media/audit-logs", "referrals", "auctions/qualifications",
                "incentives/rankings/2026-03-04", "users", "listings")
                .flatMap(path -> Stream.of(ActorRole.GUEST, ActorRole.MEMBER, ActorRole.REVIEWER)
                        .map(role -> Arguments.of(path, role)));
    }

    @ParameterizedTest
    @MethodSource("unauthorizedRequests")
    @DisplayName("匿名返回 401，会员与审核员返回 403，均不生成附件或记成功审计")
    void requiresAdmin(String path, ActorRole role) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/v1/admin/" + path + "/export");
        if (role != ActorRole.GUEST)
            request.with(user("operator").roles(role.roleName()));

        mvc.perform(request).andExpect(status().is(role == ActorRole.GUEST ? 401 : 403))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION));
        verifyNoInteractions(snapshot, audit);
    }

    @Test
    @DisplayName("未知格式在读取数据与生成下载审计前返回 400")
    void rejectsUnknownFormat() throws Exception {
        mvc.perform(get("/api/v1/admin/users/export").param("format", "pdf")
                .with(user("operator").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION));
        verifyNoInteractions(snapshot, audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"audit-logs", "media/audit-logs", "referrals", "auctions/qualifications",
            "incentives/rankings/2026-03-04", "users", "listings"})
    @DisplayName("七个入口均将显式的 xlsx 请求交给工作簿生成器")
    void selectsWorkbook(String path) throws Exception {
        mvc.perform(get("/api/v1/admin/" + path + "/export").param("format", "xlsx").accept(AdminExportResponses.XLSX)
                .with(user("operator").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isOk()).andExpect(content().contentType(AdminExportResponses.XLSX));

        verify(snapshot).write(any(), eq(ExportFormat.XLSX), any());
    }

    @Test
    @DisplayName("审计写入失败时，下载尚未提交且错误响应没有附件头")
    void auditFailurePreventsDownload() throws Exception {
        doThrow(new IllegalStateException("记录失败")).when(audit).record(any(), any(), any(), anyInt());

        mvc.perform(get("/api/v1/admin/users/export").with(user("operator").roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION));
    }
}
