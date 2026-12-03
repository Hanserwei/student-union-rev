package com.studentunion.incentive.web.sync;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.incentive.application.IncentiveSyncService;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IncentiveSyncController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class})
@DisplayName("可信采集入口")
class IncentiveSyncWebTests {
    private static final String ROOT = "/api/v1/admin/incentives";
    private static final String SPEECH = ROOT + "/speech-samples";
    private static final String SAMPLE = """
            {"telegramUserId":42,"messageCount":7,"statDate":"2026-01-01","sampledAt":"2026-01-01T11:00:00Z"}
            """;
    @Autowired MockMvc mvc;
    @MockitoBean IncentiveSyncService sync;

    @ParameterizedTest
    @ValueSource(strings = {"/speech-samples",
            "/tasks/00000000-0000-0000-0000-000000000001/members/00000000-0000-0000-0000-000000000002/progress"})
    @DisplayName("有会话和 CSRF 的普通会员也无法上报统计或修改任务进度")
    void rejectsMember(String path) throws Exception {
        mvc.perform(withCsrf(put(ROOT + path)).with(user("member").roles(ActorRole.MEMBER.roleName())))
                .andExpect(status().isForbidden());

        verifyNoInteractions(sync);
    }

    @Test
    @DisplayName("管理员须带有效 CSRF 才能写入发言数")
    void rejectsMissingCsrf() throws Exception {
        mvc.perform(put(SPEECH).with(user("collector").roles(ActorRole.ADMIN.roleName()))
                        .contentType("application/json").content(SAMPLE))
                .andExpect(status().isForbidden());

        verifyNoInteractions(sync);
    }

    @Test
    @DisplayName("合法管理员可按 Telegram 标识上报累计快照")
    void acceptsSnapshot() throws Exception {
        mvc.perform(admin(put(SPEECH)).contentType("application/json").content(SAMPLE))
                .andExpect(status().isNoContent());

        verify(sync).speech(42, LocalDate.parse("2026-01-01"), 7, Instant.parse("2026-01-01T11:00:00Z"));
    }

    @Test
    @DisplayName("任务进度按路径中指定的目标会员写入")
    void acceptsProgress() throws Exception {
        UUID task = UUID.randomUUID();
        UUID owner = UUID.randomUUID();

        mvc.perform(admin(put(ROOT + "/tasks/{task}/members/{owner}/progress", task, owner))
                        .contentType("application/json").content("{\"observed\":2}"))
                .andExpect(status().isNoContent());

        verify(sync).task(owner, task, 2);
    }

    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) throws Exception {
        return withCsrf(request).with(user("collector").roles(ActorRole.ADMIN.roleName()));
    }

    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return request.cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue());
    }
}
