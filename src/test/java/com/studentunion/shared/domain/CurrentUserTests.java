package com.studentunion.shared.domain;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

@DisplayName("当前领域主体")
class CurrentUserTests {

    @Test
    @DisplayName("匿名工厂构造仅有 GUEST 角色且没有主体标识的用户")
    void createsGuest() {
        CurrentUser guest = CurrentUser.guest();

        assertThat(guest.principalId()).isNull();
        assertThat(guest.roles()).containsExactly(ActorRole.GUEST);
        assertThat(guest.isGuest()).isTrue();
        assertThat(guest.isAuthenticated()).isFalse();
    }

    @Test
    @DisplayName("已认证主体依据实际持有的角色提供领域查询")
    void exposesAuthenticatedRolePredicates() {
        CurrentUser user = new CurrentUser("principal-1", Set.of(ActorRole.MEMBER, ActorRole.REVIEWER));

        assertThat(user.isAuthenticated()).isTrue();
        assertThat(user.isGuest()).isFalse();
        assertThat(user.hasRole(ActorRole.MEMBER)).isTrue();
        assertThat(user.hasRole(ActorRole.ADMIN)).isFalse();
        assertThat(user.hasAnyRole(ActorRole.ADMIN, ActorRole.REVIEWER)).isTrue();
        assertThat(user.hasAnyRole(ActorRole.ADMIN, ActorRole.GUEST)).isFalse();
        assertThat(user.hasAnyRole()).isFalse();
    }

    @Test
    @DisplayName("角色集合为不可变快照，外部修改不会改变授权结果")
    void copiesRoleSet() {
        EnumSet<ActorRole> roles = EnumSet.of(ActorRole.MEMBER);
        CurrentUser user = new CurrentUser("principal-1", roles);

        roles.add(ActorRole.ADMIN);

        assertThat(user.roles()).containsExactly(ActorRole.MEMBER);
        assertThatExceptionOfType(UnsupportedOperationException.class)
                .isThrownBy(() -> user.roles().add(ActorRole.ADMIN));
    }

    @ParameterizedTest
    @MethodSource("invalidGuestRoles")
    @DisplayName("无主体标识时只允许 GUEST 角色")
    void rejectsInconsistentGuest(Set<ActorRole> roles) {
        assertThatIllegalArgumentException().isThrownBy(() -> new CurrentUser(null, roles));
    }

    static Stream<Set<ActorRole>> invalidGuestRoles() {
        return Stream.of(Set.of(), Set.of(ActorRole.MEMBER), Set.of(ActorRole.GUEST, ActorRole.ADMIN));
    }

    @ParameterizedTest
    @MethodSource("invalidAuthenticatedRoles")
    @DisplayName("已认证主体拒绝空角色集合及任何 GUEST 角色")
    void rejectsInconsistentAuthenticatedUser(Set<ActorRole> roles) {
        assertThatIllegalArgumentException().isThrownBy(() -> new CurrentUser("principal-1", roles));
    }

    static Stream<Set<ActorRole>> invalidAuthenticatedRoles() {
        return Stream.of(Set.of(), Set.of(ActorRole.GUEST), Set.of(ActorRole.ADMIN, ActorRole.GUEST));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    @DisplayName("已认证主体必须具有可用的非空白标识")
    void rejectsBlankPrincipalId(String principalId) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new CurrentUser(principalId, Set.of(ActorRole.MEMBER)))
                .withMessageContaining("non-blank principal ID");
    }

    @Test
    @DisplayName("角色集合为空值时提供明确诊断")
    void rejectsNullRoleSet() {
        assertThatNullPointerException().isThrownBy(() -> new CurrentUser("principal-1", null))
                .withMessage("Roles must not be null");
    }
}
