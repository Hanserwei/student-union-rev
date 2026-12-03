package com.studentunion.auction.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.studentunion.auction.application.AuctionBiddingService;
import com.studentunion.auction.application.AuctionQueries;
import com.studentunion.auction.application.browse.LobbyTab;
import com.studentunion.auction.application.browse.MyAuctionTab;
import com.studentunion.auction.application.browse.AuctionCard;
import com.studentunion.auction.application.view.AuctionDetail;
import com.studentunion.auction.application.view.BidEligibility;
import com.studentunion.auction.application.view.BidReceipt;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;
import com.studentunion.shared.web.testsupport.TestEndpointsController;
import com.studentunion.shared.web.testsupport.WebSliceTestConfig;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuctionController.class)
@Import({WebSliceTestConfig.class, TestEndpointsController.class, CurrentUserResolver.class})
@DisplayName("会员竞拍路由、资格与 SPA 出价")
class AuctionWebTests {
    private static final String LOBBY = "/api/v1/auctions";
    private static final String MINE = "/api/v1/me/auctions";
    private final UUID id = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    @Autowired MockMvc mvc;
    @MockitoBean AuctionQueries queries;
    @MockitoBean AuctionBiddingService bids;

    @ParameterizedTest
    @ValueSource(strings = {LOBBY, LOBBY+"/{id}", MINE})
    @DisplayName("游客读取大厅、详情与个人记录返回 401")
    void guestCannotRead(String path) throws Exception {
        mvc.perform(get(path, id)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("游客未携带 CSRF 发起会员写操作仍返回认证错误")
    void unauthenticatedWriteWithoutCsrf() throws Exception {
        mvc.perform(bid(200))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    @DisplayName("持有合法 CSRF 的游客出价返回 401")
    void guestCannotBid() throws Exception {
        mvc.perform(csrf(bid(200))).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @EnumSource(LobbyTab.class)
    @DisplayName("大厅 Tab 以标准分页返回")
    void lobbyTabs(LobbyTab tab) throws Exception {
        when(queries.lobby(tab, PageQuery.of(0))).thenReturn(new PageResult<>(List.of(), PageQuery.of(0), 0));

        mvc.perform(member(get(LOBBY).param("tab", tab.name()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @ParameterizedTest
    @EnumSource(MyAuctionTab.class)
    @DisplayName("个人 Tab 只委托当前认证会员的查询")
    void mineTabs(MyAuctionTab tab) throws Exception {
        when(queries.mine(owner, tab, PageQuery.of(0))).thenReturn(new PageResult<>(List.of(), PageQuery.of(0), 0));

        mvc.perform(member(get(MINE).param("tab", tab.name()))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {LOBBY, MINE})
    @DisplayName("未知 Tab 返回参数错误")
    void invalidTab(String path) throws Exception {
        mvc.perform(member(get(path).param("tab", "UNKNOWN"))).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("详情给出本人资金快照及资格判断")
    void eligibility() throws Exception {
        Instant now = WebSliceTestConfig.NOW;
        AuctionCard card = new AuctionCard(id, "资格", null, 200, 100, null, 0, now, now.plusSeconds(100),
                AuctionStatus.ACTIVE, true);
        BidEligibility eligibility = new BidEligibility(true, 5, 800, 0, null, 200L, true, null);
        when(queries.detail(id, owner)).thenReturn(new AuctionDetail(card, "说明", "规则", "须知",
                new AuctionRules(200,100,60,30,300,"SAPPER","工兵"), now.plusSeconds(100),
                0,300,List.of(),null,eligibility));

        mvc.perform(member(get(LOBBY + "/{id}", id))).andExpect(status().isOk())
                .andExpect(jsonPath("$.eligibility.telegramBound").value(true))
                .andExpect(jsonPath("$.eligibility.minNextBidAmount").value(200))
                .andExpect(jsonPath("$.eligibility.availablePoints").value(800))
                .andExpect(jsonPath("$.eligibility.canBid").value(true));
    }

    @Test
    @DisplayName("会员携带 SPA Token 出价成功返回 201 和实际新增冻结额")
    void successfulBid() throws Exception {
        Instant now = WebSliceTestConfig.NOW;
        when(bids.placeBid(id, owner, 500)).thenReturn(new BidReceipt(UUID.randomUUID(), 500, 200, 500, 30, now.plusSeconds(60), now));

        mvc.perform(csrf(member(bid(500)))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.incrementalFreezeAmount").value(200))
                .andExpect(jsonPath("$.totalFrozenForSession").value(500));
    }

    @Test
    @DisplayName("未同时提供 CSRF Cookie 和请求头的会员出价返回 403")
    void missingCsrf() throws Exception {
        mvc.perform(member(bid(200))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("金额必须为正")
    void invalidAmount() throws Exception {
        mvc.perform(csrf(member(bid(0)))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("低于最低加价返回业务错误")
    void belowMinimum() throws Exception {
        when(bids.placeBid(id, owner, 10)).thenThrow(new BusinessException("出价低于起拍价"));

        mvc.perform(csrf(member(bid(10)))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BUSINESS_ERROR"));
    }

    @Test
    @DisplayName("截止后出价返回冲突")
    void closed() throws Exception {
        when(bids.placeBid(id, owner, 200)).thenThrow(new ConflictException("已截止"));

        mvc.perform(csrf(member(bid(200)))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    private MockHttpServletRequestBuilder bid(long amount) {
        return post(LOBBY + "/{id}/bids", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bidAmount\":" + amount + "}");
    }

    private MockHttpServletRequestBuilder member(MockHttpServletRequestBuilder request) {
        return request.with(user(owner.toString()).roles(ActorRole.MEMBER.roleName()));
    }

    private MockHttpServletRequestBuilder csrf(MockHttpServletRequestBuilder request) throws Exception {
        Cookie token = CsrfTestTokens.issue(mvc);
        return request.cookie(token).header(CsrfTestTokens.HEADER_NAME, token.getValue());
    }
}
