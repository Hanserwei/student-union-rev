package com.studentunion.shared.security;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.ForbiddenException;

/** 按当前账号的分城授权与站点启用状态确定审核范围，撤回授权从下一次检查起生效。 */
@Component
public final class ReviewCityAuthorizer {
    private final ReviewerCityGrantLookup grants;
    private final ReviewCityDirectory directory;

    ReviewCityAuthorizer(ReviewerCityGrantLookup grants, ReviewCityDirectory directory) {
        this.grants = grants;
        this.directory = directory;
    }

    /** 检查服务端角色和城市分配。目标对象的同城归属由各用例单独核对。 */
    public boolean mayReview(CurrentUser actor, CityCode city) {
        return grantedCities(actor).contains(city);
    }

    /**
     * 在读取城市统计、对象及其私有材料之前校验城市范围。
     * @throws ForbiddenException 用户缺少本城的有效审核权限
     */
    public void requireReview(CurrentUser actor, CityCode city) {
        if (!mayReview(actor, city)) {
            throw new ForbiddenException("当前主体没有本城审核权限");
        }
    }

    /** 返回实际可审核的启用城市，管理员可处理全部启用站点。 */
    public Set<CityCode> grantedCities(CurrentUser actor) {
        if (actor.hasRole(ActorRole.ADMIN)) {
            return directory.enabledCities();
        }
        if (!actor.hasRole(ActorRole.REVIEWER)) {
            return Set.of();
        }
        UUID id = UUID.fromString(Objects.requireNonNull(actor.principalId()));
        Set<String> assignedCities = grants.grantedCities(id);
        return directory.enabledCities().stream()
                .filter(city -> assignedCities.contains(city.value()))
                .collect(Collectors.toUnmodifiableSet());
    }
}
