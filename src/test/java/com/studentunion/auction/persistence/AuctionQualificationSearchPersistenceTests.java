package com.studentunion.auction.persistence;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.auction.application.admin.view.AuctionQualificationEntry;
import com.studentunion.shared.domain.PageResult;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("中标资格台账检索")
class AuctionQualificationSearchPersistenceTests extends AuctionAdminFixture {
    @ParameterizedTest
    @ValueSource(strings = {"WinnER", "中文昵称", "兵资", "%"})
    @DisplayName("按用户名、昵称或场次标题做字面子串检索，停用会员仍可核对")
    void search(String q) {
        open();
        UUID winner = member();
        bidding.placeBid(auctionId, winner, 200);
        clock.set(END);
        service.settleNow(auctionId, reads.detail(auctionId).version(), admin);
        String username = "Winner" + winner.toString().substring(0, 8);
        jdbc.sql("UPDATE user_account SET username=?,display_name='历史中文昵称',status='SUSPENDED' WHERE id=?")
                .params(username, winner).update();

        PageResult<AuctionQualificationEntry> page = reads.qualifications(null, auctionId, "SAPPER", q, PAGE);

        if (q.equals("%")) {
            assertThat(page.totalElements()).isZero();
            assertThat(page.items()).isEmpty();
        } else {
            assertThat(page.totalElements()).isOne();
            assertThat(page.items()).singleElement().satisfies(item -> {
                assertThat(item.username()).isEqualTo(username);
                assertThat(item.displayName()).isEqualTo("历史中文昵称");
                assertThat(item.auctionTitle()).isEqualTo("工兵资格");
            });
        }
    }
}
