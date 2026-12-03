package com.studentunion.shared.domain;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("领域角色与权限映射")
class ActorRoleTests {

    @ParameterizedTest
    @CsvSource({"GUEST, ROLE_GUEST", "MEMBER, ROLE_MEMBER", "REVIEWER, ROLE_REVIEWER", "ADMIN, ROLE_ADMIN"})
    @DisplayName("角色名和权限字符串可按统一契约双向映射")
    void mapsRoleAuthorities(ActorRole role, String authority) {
        assertThat(role.roleName()).isEqualTo(role.name());
        assertThat(role.authority()).isEqualTo(authority);
        assertThat(ActorRole.fromAuthority(authority)).contains(role);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"MEMBER", "role_member", "ROLE_UNKNOWN", " ROLE_ADMIN", "SCOPE_read"})
    @DisplayName("未知、空值和大小写不匹配的权限无法转换为领域角色")
    void ignoresUnknownAuthority(@Nullable String authority) {
        assertThat(ActorRole.fromAuthority(authority)).isEmpty();
    }
}
