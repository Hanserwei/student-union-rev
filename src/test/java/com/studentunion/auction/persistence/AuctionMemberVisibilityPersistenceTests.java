package com.studentunion.auction.persistence;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.studentunion.auction.application.AuctionQueries;
import com.studentunion.auction.application.browse.AuctionCard;
import com.studentunion.auction.application.browse.LobbyTab;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.shared.error.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("待上架与已取消场次的会员可见性")
class AuctionMemberVisibilityPersistenceTests extends AuctionAdminFixture {
    @Autowired AuctionQueries memberReads;

    @Test
    @DisplayName("即使时间窗已结束，待上架配置也只在管理端可读")
    void scheduledVisibleOnlyToOperations() {
        clock.set(END);
        assertThat(reads.detail(auctionId).status()).isEqualTo(AuctionStatus.SCHEDULED);

        assertThat(memberReads.lobby(LobbyTab.ALL, PAGE).items()).extracting(AuctionCard::id).doesNotContain(auctionId);
        assertThat(memberReads.lobby(LobbyTab.ENDED, PAGE).items()).extracting(AuctionCard::id).doesNotContain(auctionId);
        assertThatThrownBy(() -> memberReads.detail(auctionId, UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> memberReads.bidHistory(auctionId, null, PAGE)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("截止之前取消的场次立即归入已结束且没有中标资格")
    void cancelledIsEnded() {
        service.cancel(auctionId, initialVersion, "取消安排", admin);

        assertThat(memberReads.lobby(LobbyTab.ENDED, PAGE).items()).extracting(AuctionCard::id).contains(auctionId);
        assertThat(memberReads.detail(auctionId, member()).winner()).isNull();
    }
}
