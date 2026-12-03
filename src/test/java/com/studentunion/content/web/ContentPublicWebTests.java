package com.studentunion.content.web;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.studentunion.content.application.ContentQueryService;
import com.studentunion.content.application.view.FaqView;
import com.studentunion.content.application.view.LinkView;
import com.studentunion.content.application.view.NoticeView;
import com.studentunion.content.application.view.editorial.AnnouncementCard;
import com.studentunion.content.application.view.editorial.AnnouncementDetail;
import com.studentunion.content.application.view.editorial.EntertainmentCard;
import com.studentunion.content.application.view.editorial.EntertainmentChannel;
import com.studentunion.content.application.view.editorial.EntertainmentDetail;
import com.studentunion.content.application.view.editorial.MediaView;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.content.domain.entertainment.EntertainmentCategory;
import com.studentunion.content.domain.entertainment.EntertainmentMediaType;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ErrorCode;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static com.studentunion.shared.web.city.CityContextResolver.CITY_HEADER;
import static com.studentunion.shared.web.testsupport.ProblemAssertions.expectProblem;
import static com.studentunion.shared.web.testsupport.WebSliceTestConfig.NOW;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ContentPublicController.class)
@Import(WebSliceTestConfig.class)
@DisplayName("C 端内容浏览契约")
class ContentPublicWebTests {
    private static final String BASE = "/api/v1/public/";
    private static final CityCode CD = new CityCode("cd");
    private static final UUID ID = UUID.randomUUID();
    private static final PageQuery FIRST = PageQuery.of(0);

    @Autowired MockMvc mvc;
    @MockitoBean ContentQueryService content;

    @Test
    @DisplayName("有效通知返回按编辑顺序展示的导航")
    void notices() throws Exception {
        when(content.notices(CD)).thenReturn(List.of(new NoticeView(ID, "站点通知", "摘要", "正文", NOW,
                null, List.of(new LinkView("入口", "https://example.org/guide")))));

        mvc.perform(get(BASE + "notices/active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].links[0].url").value("https://example.org/guide"));
    }

    @Test
    @DisplayName("公告分页保留置顶、新近标记及命中总数")
    void announcementFeed() throws Exception {
        AnnouncementCard card = new AnnouncementCard(ID, AnnouncementCategory.NEWCOMER, "目录更新", "摘要",
                null, "编辑", null, true, 0, NOW, true);
        when(content.announcements(CD, FIRST)).thenReturn(new PageResult<>(List.of(card), FIRST, 1));

        mvc.perform(get(BASE + "announcements"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].pinned").value(true))
                .andExpect(jsonPath("$.items[0].isNew").value(true))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("公告详情展开话题、正文与站内编号")
    void announcementDetail() throws Exception {
        when(content.announcement(CD, ID)).thenReturn(new AnnouncementDetail(ID, AnnouncementCategory.OFFICIAL,
                "标题", "摘要", null, "编辑", null, false, 0, NOW, false, null, "正文",
                List.of("本周"), List.of("CD-101"), List.of()));

        mvc.perform(get(BASE + "announcements/{id}", ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topics[0]").value("本周"))
                .andExpect(jsonPath("$.body").value("正文"))
                .andExpect(jsonPath("$.referencedListingCodes[0]").value("CD-101"));
    }

    @Test
    @DisplayName("FAQ 检索把请求城市与关键词一并交给内容服务")
    void faqs() throws Exception {
        when(content.faqs(new CityCode("cq"), "积分")).thenReturn(List.of(new FaqView(ID, "积分规则", "官方解答", 1, NOW, "社区", List.of("积分"))));

        mvc.perform(get(BASE + "faqs").header(CITY_HEADER, "cq").param("q", "积分"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].question").value("积分规则"))
                .andExpect(jsonPath("$[0].updatedAt").value(NOW.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALL", "PRIVATE_CINEMA"})
    @DisplayName("全栏目与具体分类返回精选和普通分页")
    void entertainmentChannel(String input) throws Exception {
        EntertainmentCard card = new EntertainmentCard(ID, EntertainmentCategory.PRIVATE_CINEMA,
                "影厅精选", "摘要", null, true, NOW);
        when(content.entertainments(CD, input.equals("ALL") ? null : EntertainmentCategory.PRIVATE_CINEMA, FIRST))
                .thenReturn(new EntertainmentChannel(List.of(card), new PageResult<>(List.of(), FIRST, 0), List.of(card.category())));

        mvc.perform(get(BASE + "entertainments").param("category", input))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.featured[0].title").value("影厅精选"))
                .andExpect(jsonPath("$.posts.items").isEmpty());
    }

    @Test
    @DisplayName("娱乐详情按明示类型返回媒体")
    void entertainmentDetail() throws Exception {
        when(content.entertainment(CD, ID)).thenReturn(new EntertainmentDetail(ID, EntertainmentCategory.PRIVATE_CINEMA,
                "影厅指南", "摘要", null, true, NOW, "正文", List.of(new MediaView(EntertainmentMediaType.IMAGE,
                "https://example.org/cover.jpg", null)), List.of()));

        mvc.perform(get(BASE + "entertainments/{id}", ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.media[0].mediaType").value("IMAGE"));
    }

    @Test
    @DisplayName("未知娱乐分类通过公共错误契约返回 400")
    void invalidCategory() throws Exception {
        expectProblem(mvc, get(BASE + "entertainments").param("category", "unknown"),
                HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED);
    }
}
