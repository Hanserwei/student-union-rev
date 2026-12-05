package com.studentunion.shared.security;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ForbiddenException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("审核分城授权")
class ReviewCityAuthorizerTests {
    private static final CityCode CD = new CityCode("cd");
    private static final CityCode CQ = new CityCode("cq");
    private static final UUID ID = UUID.randomUUID();
    private static final CurrentUser REVIEWER = new CurrentUser(ID.toString(), Set.of(ActorRole.REVIEWER));

    private final Set<String> grants = new HashSet<>(Set.of("cd", "off"));
    private final ReviewCityAuthorizer authorization = new ReviewCityAuthorizer(
            reviewerId -> reviewerId.equals(ID) ? grants : Set.of(), () -> Set.of(CD, CQ));

    @Test
    @DisplayName("管理员可处理所有已启用站点")
    void adminScope() {
        CurrentUser admin = new CurrentUser(ID.toString(), Set.of(ActorRole.ADMIN));
        assertThat(authorization.grantedCities(admin)).containsExactlyInAnyOrder(CD, CQ);
        assertThat(authorization.mayReview(admin, new CityCode("off"))).isFalse();
    }

    @Test
    @DisplayName("停用或未分配的城市均不在审核员范围内")
    void enabledAssignedCities() {
        assertThat(authorization.grantedCities(REVIEWER)).containsExactly(CD);
        assertThatThrownBy(() -> authorization.requireReview(REVIEWER, CQ)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("撤回分城后下一次授权检查立即拒绝该城市")
    void revokedCity() {
        assertThat(authorization.mayReview(REVIEWER, CD)).isTrue();
        grants.clear();

        assertThat(authorization.mayReview(REVIEWER, CD)).isFalse();
    }

    @Test
    @DisplayName("持有普通会员角色即便出现在分配表也不可审核")
    void memberRejected() {
        CurrentUser member = new CurrentUser(ID.toString(), Set.of(ActorRole.MEMBER));
        assertThatThrownBy(() -> authorization.requireReview(member, CD)).isInstanceOf(ForbiddenException.class);
        assertThat(authorization.grantedCities(CurrentUser.guest())).isEmpty();
    }
}
