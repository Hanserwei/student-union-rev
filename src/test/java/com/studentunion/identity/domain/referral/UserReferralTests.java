package com.studentunion.identity.domain.referral;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.shared.error.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Telegram 绑定与邀请资格")
class UserReferralTests {
    private final UUID inviter = UUID.randomUUID();
    private final UUID invitee = UUID.randomUUID();

    @Test
    @DisplayName("不能邀请自己")
    void rejectsSelfInvitation() {
        assertThatThrownBy(() -> UserReferral.pending(inviter, inviter, "DEMO")).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("未完成绑定时保持待生效")
    void waitsForBinding() {
        UserReferral referral = UserReferral.pending(inviter, invitee, "DEMO");

        referral.qualify(false, Instant.EPOCH);

        assertThat(referral.events()).isEmpty();
    }

    @Test
    @DisplayName("首次绑定生成邀请事件，重复绑定不会再次生效")
    void qualifiesOnce() {
        UserReferral referral = UserReferral.pending(inviter, invitee, "DEMO");

        referral.qualify(true, Instant.EPOCH);
        assertThat(referral.events()).singleElement().satisfies(event -> {
            assertThat(event.inviteeUserId()).isEqualTo(invitee);
            assertThat(event.inviterUserId()).isEqualTo(inviter);
            assertThat(event.occurredAt()).isEqualTo(Instant.EPOCH);
        });
        referral.clearEvents();
        referral.qualify(true, Instant.EPOCH.plusSeconds(5));
        assertThat(referral.events()).isEmpty();
    }
}
