package com.studentunion.auction.web.admin.batch;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.auction.application.AuctionAdminService;
import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.batch.testsupport.AdminBatchWebFixture;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.web.testsupport.CsrfTestTokens;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuctionBatchController.class)
@DisplayName("竞拍批量写限制")
class AuctionBatchWebTests extends AdminBatchWebFixture {
    @MockitoBean AuctionAdminService auctions;

    @ParameterizedTest
    @ValueSource(strings = {"activate", "settle", "cancel", "delete"})
    @DisplayName("超过五十场时在任何场次加锁前返回 400")
    void rejectsOversize(String action) throws Exception {
        List<VersionedTarget<UUID>> items = IntStream.range(0, 51)
                .mapToObj(index -> new VersionedTarget<>(new UUID(0, index), 0L)).toList();
        ObjectNode body = json.createObjectNode().set("items", json.valueToTree(items));
        if (action.equals("cancel") || action.equals("delete")) body.put("reason", "复核");

        submit(POST, "auctions/batch-" + action, json.writeValueAsString(body)).andExpect(status().isBadRequest());

        verifyNoInteractions(auctions, transactions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"activate", "settle", "cancel", "delete"})
    @DisplayName("审核员携带 CSRF 仍不能批量处置竞拍")
    void requiresAdmin(String action) throws Exception {
        mvc.perform(CsrfTestTokens.withToken(mvc, adminRequest(POST, "auctions/batch-" + action, "{}"))
                        .with(user("reviewer").roles(ActorRole.REVIEWER.roleName())))
                .andExpect(status().isForbidden());
        verifyNoInteractions(auctions, transactions);
    }
}
