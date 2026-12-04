package com.studentunion.identity.web.profile;

import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.identity.application.profile.ProfileMaintenance;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MemberProfileController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("本人资料接口")
class MemberProfileWebTests {
    @Autowired MockMvc mvc;
    @MockitoBean ProfileMaintenance profiles;
    private final UUID owner = UUID.randomUUID();

    @Test
    @DisplayName("修改昵称取认证主体，字段清理首尾空格后交给资料服务")
    void changesOwnDisplayName() throws Exception {
        mvc.perform(member(patch("/api/v1/me/display-name")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"　月光 🌙　\"}")).andExpect(status().isNoContent());

        verify(profiles).changeDisplayName(owner, "月光 🌙");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"displayName\":null}", "{\"displayName\":\"　 \"}", "{\"displayName\":\"含\\n换行\"}"})
    @DisplayName("昵称字段未提供或非法时返回中文字段错误")
    void rejectsInvalidDisplayName(String body) throws Exception {
        mvc.perform(member(patch("/api/v1/me/display-name")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("displayName"));
        verifyNoInteractions(profiles);
    }

    @Test
    @DisplayName("修改昵称需要 CSRF 证明")
    void nicknameRequiresCsrf() throws Exception {
        mvc.perform(patch("/api/v1/me/display-name").with(user(owner.toString()).roles(ActorRole.MEMBER.roleName()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"月光\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(profiles);
    }

    @Test
    @DisplayName("同步头像从已验证会话取得用户，无需客户端提供地址")
    void usesOwnTelegramSnapshot() throws Exception {
        mvc.perform(member(post("/api/v1/me/avatar/telegram"))).andExpect(status().isNoContent());

        verify(profiles).useTelegramAvatar(owner);
    }

    @Test
    @DisplayName("缺少 CSRF 时无法修改 Telegram 头像")
    void requiresCsrf() throws Exception {
        mvc.perform(post("/api/v1/me/avatar/telegram").with(user(owner.toString()).roles(ActorRole.MEMBER.roleName())))
                .andExpect(status().isForbidden());

        verifyNoInteractions(profiles);
    }

    private MockHttpServletRequestBuilder member(MockHttpServletRequestBuilder request) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return request.with(user(owner.toString()).roles(ActorRole.MEMBER.roleName()))
                .cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue());
    }
}
