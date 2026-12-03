package com.studentunion.shared.security;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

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

    private final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
    private final ReviewCityAuthorizer authorization = new ReviewCityAuthorizer(
            new ReviewCityAuthorization(Map.of(ID, Set.of("cd", "off"))),
            beans.getBeanProvider(ReviewerCityGrantLookup.class), () -> Set.of(CD, CQ));

    @Test
    @DisplayName("管理员可处理所有已启用站点")
    void adminScope() {
        CurrentUser admin = new CurrentUser(ID.toString(), Set.of(ActorRole.ADMIN));
        assertThat(authorization.grantedCities(admin)).containsExactlyInAnyOrder(CD, CQ);
        assertThat(authorization.mayReview(admin, new CityCode("off"))).isFalse();
    }

    @Test
    @DisplayName("审核员静态分配不会授予停用城市和其他城市")
    void staticScope() {
        assertThat(authorization.grantedCities(REVIEWER)).containsExactly(CD);
        assertThatThrownBy(() -> authorization.requireReview(REVIEWER, CQ)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("动态授权与静态分配取并集，授权撤销对下一次检查立即生效")
    void dynamicScope() {
        Set<String> grants = new java.util.HashSet<>(Set.of("cq"));
        beans.registerSingleton("grants", (ReviewerCityGrantLookup) id -> id.equals(ID) ? grants : Set.of());

        assertThat(authorization.grantedCities(REVIEWER)).containsExactlyInAnyOrder(CD, CQ);
        grants.clear();
        assertThat(authorization.mayReview(REVIEWER, CQ)).isFalse();
    }

    @Test
    @DisplayName("持有普通会员角色即便出现在分配表也不可审核")
    void memberRejected() {
        CurrentUser member = new CurrentUser(ID.toString(), Set.of(ActorRole.MEMBER));
        assertThatThrownBy(() -> authorization.requireReview(member, CD)).isInstanceOf(ForbiddenException.class);
        assertThat(authorization.grantedCities(CurrentUser.guest())).isEmpty();
    }
}
