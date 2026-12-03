package com.studentunion.identity.domain.account;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("会员治理聚合不变式")
class UserAccountAdminTests {
    private final UserAccount account = UserAccount.register("member");

    @Test
    @DisplayName("停用及恢复只改变认证资格")
    void changesStatus() {
        account.suspend();
        assertThat(account.status()).isEqualTo(AccountStatus.SUSPENDED);

        account.activate();
        assertThat(account.status()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.roles()).containsExactly(ActorRole.MEMBER);
    }

    @Test
    @DisplayName("已停用的账号不能重复停用")
    void rejectsRepeatedSuspension() {
        account.suspend();
        assertThatThrownBy(account::suspend).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("有效账号不能再次恢复")
    void rejectsRepeatedActivation() {
        assertThatThrownBy(account::activate).isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("授权替换与调用方可变集合隔离")
    void copiesRoleSet() {
        EnumSet<ActorRole> roles = EnumSet.of(ActorRole.REVIEWER, ActorRole.ADMIN);
        account.replaceRoles(roles);
        roles.clear();

        assertThat(account.roles()).containsExactlyInAnyOrder(ActorRole.REVIEWER, ActorRole.ADMIN);
    }

    @ParameterizedTest
    @MethodSource("invalidRoles")
    @DisplayName("非法角色集被整体拒绝并保留旧权限")
    void rejectsInvalidRoles(Set<ActorRole> roles) {
        assertThatThrownBy(() -> account.replaceRoles(roles)).isInstanceOf(BusinessException.class);

        assertThat(account.roles()).containsExactly(ActorRole.MEMBER);
    }

    static Stream<Set<ActorRole>> invalidRoles() {
        return Stream.of(Set.of(), Set.of(ActorRole.GUEST), Set.of(ActorRole.MEMBER, ActorRole.GUEST));
    }
}
