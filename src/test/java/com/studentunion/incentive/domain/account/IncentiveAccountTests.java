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

@DisplayName("积分账户的冻结、返还与成交不变式")
class IncentiveAccountTests {
    private final UUID user = UUID.randomUUID();
    private final IncentiveAccount account = new IncentiveAccount(user, 100, 30, 5, 0);

    @Test
    @DisplayName("冻结恰好等于可用余额时，两端等额转移且保持信誉")
    void freezesEntireBalance() {
        account.freeze(100);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 0, 130, 5));
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 101, Long.MAX_VALUE})
    @DisplayName("非正金额与可用余额不足均拒绝冻结")
    void rejectsInvalidFreeze(long amount) {
        assertThatThrownBy(() -> account.freeze(amount)).isInstanceOf(BusinessException.class);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 100, 30, 5));
    }

    @Test
    @DisplayName("返还将冻结积分全额转回可用余额")
    void refundsFrozenAmount() {
        account.refund(30);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 130, 0, 5));
    }

    @Test
    @DisplayName("中标仅核销冻结积分")
    void settlesFrozenAmount() {
        account.settle(30);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 100, 0, 5));
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 31, Long.MAX_VALUE})
    @DisplayName("返还无效金额不改变账户")
    void deniesOverRefund(long amount) {
        assertThatThrownBy(() -> account.refund(amount)).isInstanceOf(BusinessException.class);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 100, 30, 5));
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 31, Long.MAX_VALUE})
    @DisplayName("中标扣除无效金额不改变账户")
    void deniesOverSettlement(long amount) {
        assertThatThrownBy(() -> account.settle(amount)).isInstanceOf(BusinessException.class);

        assertThat(account.standing()).isEqualTo(new PointsStanding(user, 100, 30, 5));
    }
}
