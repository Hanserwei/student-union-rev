package com.studentunion.incentive.domain.account;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.incentive.PointsStanding;
import com.studentunion.shared.error.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("人工调账的单账本不变式")
class IncentiveAccountAdjustmentTests {
    private final UUID user = UUID.randomUUID();
    private final IncentiveAccount account = new IncentiveAccount(user, 12, 50, 8, 0);

    @Test
    @DisplayName("人工增加可用积分保留全部担保及原有信誉")
    void creditsAvailable() {
        account.creditAvailablePoints(20);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 32, 50, 8));
    }

    @Test
    @DisplayName("扣清可用积分仍保留全部担保")
    void debitsAvailable() {
        account.debitAvailablePoints(12);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 0, 50, 8));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, 13})
    @DisplayName("金额非正或超出可用积分时拒绝扣减，即使另有冻结积分")
    void rejectsInvalidPointsDebit(long amount) {
        assertThatThrownBy(() -> account.debitAvailablePoints(amount)).isInstanceOf(BusinessException.class);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 12, 50, 8));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, Long.MAX_VALUE - 12})
    @DisplayName("金额非正或累计积分将超过 BIGINT 时拒绝入账")
    void guardsTotalCapacity(long amount) {
        assertThatThrownBy(() -> account.creditAvailablePoints(amount)).isInstanceOf(BusinessException.class);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 12, 50, 8));
    }

    @Test
    @DisplayName("调增信誉跨过档位时只有信誉余额变化")
    void creditsReputationOnly() {
        account.creditReputation(14);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 12, 50, 22));
    }

    @Test
    @DisplayName("信誉可扣到零")
    void debitsReputationOnly() {
        account.debitReputation(8);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 12, 50, 0));
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, Long.MAX_VALUE})
    @DisplayName("信誉加账拒绝溢出和非正金额")
    void rejectsInvalidReputationCredit(long amount) {
        assertThatThrownBy(() -> account.creditReputation(amount)).isInstanceOf(BusinessException.class);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 12, 50, 8));
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 9})
    @DisplayName("信誉扣减须有足够余额且金额为正")
    void rejectsInvalidReputationDebit(long amount) {
        assertThatThrownBy(() -> account.debitReputation(amount)).isInstanceOf(BusinessException.class);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 12, 50, 8));
    }
}
