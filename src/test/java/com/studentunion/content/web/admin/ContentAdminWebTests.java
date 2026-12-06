package com.studentunion.content.web.admin;

import java.util.UUID;
import java.util.stream.Stream;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.content.application.admin.AnnouncementEditor;
import com.studentunion.content.application.admin.ContentEditContext;
import com.studentunion.content.application.admin.EntertainmentEditor;
import com.studentunion.content.application.admin.FaqEditor;
import com.studentunion.content.application.admin.NoticeEditor;
import com.studentunion.content.domain.announcement.AnnouncementRepository;
import com.studentunion.content.domain.entertainment.EntertainmentPostRepository;
import com.studentunion.content.domain.faq.FaqItemRepository;
import com.studentunion.content.domain.notice.SiteNoticeRepository;
import com.studentunion.content.infrastructure.admin.AdminAnnouncementReader;
import com.studentunion.content.infrastructure.admin.AdminBulletinReader;
import com.studentunion.content.infrastructure.admin.AdminEntertainmentReader;
import com.studentunion.content.infrastructure.admin.ContentStatsReader;
import com.studentunion.region.RegionQueryPort;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.order.OrderAllocation;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AdminNoticeController.class, AdminFaqController.class, AdminAnnouncementController.class,
        AdminEntertainmentController.class, ContentStatsController.class})
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class, ContentEditContext.class,
        AnnouncementEditor.class, EntertainmentEditor.class, FaqEditor.class, NoticeEditor.class})
@DisplayName("CMS 管理员内容编辑与访问约束")
class ContentAdminWebTests {
    private static final String ROOT = "/api/v1/admin/content/";
    private static final String ADMIN = "00000000-0000-0000-0000-000000000001";

    @Autowired MockMvc mvc;
    @MockitoBean AdminAnnouncementReader announcements;
    @MockitoBean AdminEntertainmentReader entertainments;
    @MockitoBean AdminBulletinReader bulletins;
    @MockitoBean ContentStatsReader stats;
    @MockitoBean AnnouncementRepository announcementWrites;
    @MockitoBean EntertainmentPostRepository entertainmentWrites;
    @MockitoBean SiteNoticeRepository noticeWrites;
    @MockitoBean FaqItemRepository faqWrites;
    @MockitoBean RegionQueryPort regions;
    @MockitoBean AdminAuditRecorder audit;
    @MockitoBean OrderAllocation orders;

    @ParameterizedTest
    @ValueSource(strings = {"notices", "announcements", "faqs", "entertainments", "stats"})
    @DisplayName("游客访问任一 CMS 类别均须先登录")
    void guest(String path) throws Exception {
        mvc.perform(get(ROOT + path)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @CsvSource({"notices,MEMBER", "announcements,MEMBER", "faqs,MEMBER", "entertainments,MEMBER",
            "notices,REVIEWER", "announcements,REVIEWER", "faqs,REVIEWER", "entertainments,REVIEWER"})
    @DisplayName("会员与审核员均无法编辑 CMS，即使持有效 SPA 令牌")
    void restrictsWrites(String path, ActorRole role) throws Exception {
        mvc.perform(write(post(ROOT + path), role)).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"notices", "announcements", "faqs", "entertainments", "stats"})
    @DisplayName("管理员可读取尚未发布的内容目录")
    void adminReads(String path) throws Exception {
        mvc.perform(get(ROOT + path).with(user(ADMIN).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"MEMBER", "REVIEWER"})
    @DisplayName("会员与审核员均无内容工作台统计权限")
    void statsRequireAdmin(ActorRole role) throws Exception {
        mvc.perform(get(ROOT + "stats").with(user(ADMIN).roles(role.roleName())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("内容工作台只采用显式城市筛选")
    void statsCityFilter() throws Exception {
        mvc.perform(get(ROOT + "stats").param("cityCode", "cd").header(CITY_HEADER, "cq")
                        .with(user(ADMIN).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isOk());

        verify(stats).stats(new CityCode("cd"));
    }

    @Test
    @DisplayName("FAQ 正文中的原生 HTML 在保存前被 CommonMark 校验拒绝")
    void rejectsUnsafeMarkdown() throws Exception {
        mvc.perform(write(post(ROOT + "faqs"), ActorRole.ADMIN).contentType("application/json")
                        .content("""
                                {"question":"问题","answer":"<b>正文</b>","category":"","keywords":[],"sortOrder":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @ParameterizedTest
    @MethodSource("incompleteFaqs")
    @DisplayName("创建和修订 FAQ 均须显式提交分类及关键词，缺失或传 null 时拒绝入库")
    void requiresFaqMetadata(boolean editing, String metadata, String field) throws Exception {
        MockHttpServletRequestBuilder request = editing ? put(ROOT + "faqs/{id}", UUID.randomUUID()) : post(ROOT + "faqs");
        String body = """
                {"question":"问题","answer":"官方解答","sortOrder":0,"expectedVersion":0,%s}
                """.formatted(metadata);

        mvc.perform(write(request, ActorRole.ADMIN).contentType("application/json").content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));

        verifyNoInteractions(faqWrites);
    }

    private static Stream<Arguments> incompleteFaqs() {
        return Stream.of(false, true).flatMap(editing -> Stream.of(
                Arguments.of(editing, "\"keywords\":[]", "category"),
                Arguments.of(editing, "\"keywords\":[],\"category\":null", "category"),
                Arguments.of(editing, "\"category\":\"\"", "keywords"),
                Arguments.of(editing, "\"category\":\"\",\"keywords\":null", "keywords")));
    }

    @Test
    @DisplayName("公告封面必须经过 HTTPS 外链校验")
    void rejectsUnsafeCover() throws Exception {
        mvc.perform(write(post(ROOT + "announcements"), ActorRole.ADMIN).contentType("application/json")
                        .content("""
                                {"title":"标题","summary":"摘要","body":"正文","category":"OFFICIAL","sourceName":"编辑",
                                 "coverUrl":"http://example.org/cover","pinned":false,"pinOrder":0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("发布操作须提交已读版本")
    void requiresVersionOnPublish() throws Exception {
        mvc.perform(write(post(ROOT + "announcements/{id}/publish", UUID.randomUUID()), ActorRole.ADMIN)
                        .contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("合法的管理员会话也必须提交 CSRF")
    void rejectsMissingCsrf() throws Exception {
        mvc.perform(put(ROOT + "faqs/{id}", UUID.randomUUID()).with(user(ADMIN).roles(ActorRole.ADMIN.roleName())))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @CsvSource({"notices,ADMIN,200", "notices,REVIEWER,403", "notices,MEMBER,403", "notices,GUEST,401",
            "faqs,ADMIN,200", "faqs,REVIEWER,403", "faqs,MEMBER,403", "faqs,GUEST,401"})
    @DisplayName("通知和问答的编辑详情仅对管理员开放")
    void detailRoles(String resource, ActorRole role, int httpStatus) throws Exception {
        MockHttpServletRequestBuilder request = get(ROOT + "{resource}/{id}", resource, UUID.randomUUID());
        if (role != ActorRole.GUEST) {
            request.with(user(ADMIN).roles(role.roleName()));
        }

        mvc.perform(request).andExpect(status().is(httpStatus));
    }

    @Test
    @DisplayName("管理员调整公告置顶仍须提交 SPA CSRF")
    void repinCsrf() throws Exception {
        mvc.perform(patch(ROOT + "announcements/{id}/pin", UUID.randomUUID())
                        .with(user(ADMIN).roles(ActorRole.ADMIN.roleName())).contentType("application/json")
                        .content("""
                                {"pinned":true,"pinOrder":2,"expectedVersion":0}
                                """))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"pinned\":true,\"pinOrder\":0}",
            "{\"pinned\":true,\"pinOrder\":-1,\"expectedVersion\":0}",
            "{\"pinOrder\":0,\"expectedVersion\":0}"})
    @DisplayName("缺少置顶标记、版本或位置为负时拒绝修改")
    void rejectInvalidRepin(String body) throws Exception {
        mvc.perform(write(patch(ROOT + "announcements/{id}/pin", UUID.randomUUID()), ActorRole.ADMIN)
                        .contentType("application/json").content(body))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"featured\":true}", "{\"expectedVersion\":0}", "{\"featured\":false,\"expectedVersion\":-1}"})
    @DisplayName("调整精选位置须显式提供标记和非负版本")
    void invalidFeature(String body) throws Exception {
        mvc.perform(write(patch(ROOT + "entertainments/{id}/featured", UUID.randomUUID()), ActorRole.ADMIN)
                        .contentType("application/json").content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").exists());

        verifyNoInteractions(entertainmentWrites);
    }

    private MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder request, ActorRole role) throws Exception {
        Cookie csrf = CsrfTestTokens.issue(mvc);
        return request.cookie(csrf).header(CsrfTestTokens.HEADER_NAME, csrf.getValue())
                .with(user(ADMIN).roles(role.roleName()));
    }
}
